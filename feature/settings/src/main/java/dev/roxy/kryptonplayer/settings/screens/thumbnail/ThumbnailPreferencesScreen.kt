package dev.roxy.kryptonplayer.settings.screens.thumbnail

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.ThumbnailGenerationStrategy
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSlider
import dev.roxy.kryptonplayer.core.ui.components.SingleSelectablePreference
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ThumbnailPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: ThumbnailPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    ThumbnailPreferencesContent(
        uiState = uiState,
        onNavigateUp = onNavigateUp,
        onEvent = viewModel::onEvent,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThumbnailPreferencesContent(
    uiState: ThumbnailPreferencesUiState,
    onNavigateUp: () -> Unit,
    onEvent: (ThumbnailPreferencesEvent) -> Unit,
) {
    val preferences = uiState.preferences
    var frameSliderValue by rememberSaveable { mutableFloatStateOf(preferences.thumbnailFramePosition * 100f) }
    var pendingChange by remember { mutableStateOf<ThumbnailPreferenceChange?>(null) }

    LaunchedEffect(preferences.thumbnailFramePosition, pendingChange) {
        if (pendingChange == null) {
            frameSliderValue = preferences.thumbnailFramePosition * 100f
        }
    }

    val resetIconButtonColors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MochiSettingsColors.Row,
        contentColor = MochiSettingsColors.TextPrimary,
        disabledContainerColor = MochiSettingsColors.Stage,
        disabledContentColor = MochiSettingsColors.TextMuted,
    )

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.thumbnail_generation),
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
                    .padding(horizontal = 16.dp),
            ) {
                Spacer(modifier = Modifier.height(14.dp))

                MochiCategoryHeroCard(
                    lottieRes = R.raw.mochy_anim_thumbnail,
                    title = "Thumbnail Extraction",
                    subtitle = "Key frame sampling & position target",
                    badges = listOf("${frameSliderValue.toInt()}%"),
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = "Target Preview")
                FrameScrubPreviewCard(
                    strategy = preferences.thumbnailGenerationStrategy,
                    framePercent = frameSliderValue,
                    onScrubPercent = { newPercent -> frameSliderValue = newPercent },
                    onScrubFinished = {
                        val newPosition = frameSliderValue / 100f
                        if (abs(newPosition - preferences.thumbnailFramePosition) > 0.0001f) {
                            pendingChange = ThumbnailPreferenceChange.FramePosition(newPosition)
                        }
                    },
                )

                MochiSectionLabel(text = stringResource(id = R.string.thumbnail_generation_strategy))

                Column(
                    modifier = Modifier.selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    SingleSelectablePreference(
                        title = stringResource(id = R.string.first_frame),
                        description = stringResource(id = R.string.first_frame_desc),
                        selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FIRST_FRAME,
                        onClick = {
                            if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FIRST_FRAME) return@SingleSelectablePreference
                            pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.FIRST_FRAME)
                        },
                        isFirstItem = true,
                    )
                    SingleSelectablePreference(
                        title = stringResource(id = R.string.frame_at_position),
                        description = stringResource(id = R.string.frame_at_position_desc),
                        selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE,
                        onClick = {
                            if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE) return@SingleSelectablePreference
                            pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE)
                        },
                    )
                    SingleSelectablePreference(
                        title = stringResource(id = R.string.hybrid),
                        description = stringResource(id = R.string.hybrid_desc),
                        selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.HYBRID,
                        onClick = {
                            if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.HYBRID) return@SingleSelectablePreference
                            pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.HYBRID)
                        },
                        isLastItem = true,
                    )
                }

                PreferenceSlider(
                    enabled = preferences.thumbnailGenerationStrategy != ThumbnailGenerationStrategy.FIRST_FRAME,
                    modifier = Modifier.padding(vertical = 16.dp),
                    title = stringResource(R.string.frame_position),
                    description = stringResource(R.string.frame_position_value, frameSliderValue),
                    icon = NextIcons.Frame,
                    value = frameSliderValue,
                    valueRange = 0f..100f,
                    isFirstItem = true,
                    isLastItem = true,
                    onValueChange = { frameSliderValue = it },
                    onValueChangeFinished = {
                        val newPosition = frameSliderValue / 100f
                        if (abs(newPosition - preferences.thumbnailFramePosition) > 0.0001f) {
                            pendingChange = ThumbnailPreferenceChange.FramePosition(newPosition)
                        }
                    },
                    trailingContent = {
                        FilledIconButton(
                            enabled = preferences.thumbnailGenerationStrategy != ThumbnailGenerationStrategy.FIRST_FRAME,
                            onClick = {
                                val defaultPosition = ApplicationPreferences.DEFAULT_THUMBNAIL_FRAME_POSITION
                                if (abs(defaultPosition - preferences.thumbnailFramePosition) > 0.0001f) {
                                    frameSliderValue = defaultPosition * 100f
                                    pendingChange = ThumbnailPreferenceChange.FramePosition(defaultPosition)
                                }
                            },
                            colors = resetIconButtonColors,
                        ) {
                            Icon(
                                imageVector = NextIcons.History,
                                contentDescription = stringResource(id = R.string.reset_seek_sensitivity),
                            )
                        }
                    },
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    pendingChange?.let { change ->
        NextDialog(
            onDismissRequest = {
                pendingChange = null
                frameSliderValue = preferences.thumbnailFramePosition * 100f
            },
            title = { Text(text = stringResource(id = R.string.thumbnail_generation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        when (change) {
                            is ThumbnailPreferenceChange.Strategy -> {
                                onEvent(ThumbnailPreferencesEvent.UpdateStrategy(change.strategy))
                            }
                            is ThumbnailPreferenceChange.FramePosition -> {
                                onEvent(ThumbnailPreferencesEvent.UpdateFramePosition(change.position))
                            }
                        }
                        pendingChange = null
                    },
                ) {
                    Text(text = stringResource(id = R.string.okay))
                }
            },
            dismissButton = {
                CancelButton(
                    onClick = {
                        pendingChange = null
                        frameSliderValue = preferences.thumbnailFramePosition * 100f
                    },
                )
            },
            content = {
                Text(
                    text = stringResource(id = R.string.thumbnail_setting_change_confirmation),
                    style = MaterialTheme.typography.titleSmall,
                )
            },
        )
    }
}

/**
 * Interactive 16:9 timeline filmstrip preview card showing an animated white scrub indicator
 * gliding smoothly to the selected frame target percentage.
 */
@Composable
private fun FrameScrubPreviewCard(
    strategy: ThumbnailGenerationStrategy,
    framePercent: Float,
    onScrubPercent: (Float) -> Unit,
    onScrubFinished: () -> Unit,
) {
    val isPositionEditable = strategy != ThumbnailGenerationStrategy.FIRST_FRAME
    val targetFraction = when (strategy) {
        ThumbnailGenerationStrategy.FIRST_FRAME -> 0f
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> (framePercent / 100f).coerceIn(0f, 1f)
        ThumbnailGenerationStrategy.HYBRID -> (framePercent / 100f).coerceIn(0f, 1f)
    }
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "thumbnail_scrub_fraction",
    )

    val strategyLabel = when (strategy) {
        ThumbnailGenerationStrategy.FIRST_FRAME -> "First Frame • 0%"
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> "Frame at ${framePercent.toInt()}%"
        ThumbnailGenerationStrategy.HYBRID -> "Hybrid • ${framePercent.toInt()}%"
    }
    val strategyCaption = when (strategy) {
        ThumbnailGenerationStrategy.FIRST_FRAME -> "Locked to opening keyframe at start of video"
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> "Drag timeline or slider below to adjust target frame"
        ThumbnailGenerationStrategy.HYBRID -> "Samples near ${framePercent.toInt()}% with fast fallback"
    }

    MochiSettingsCard(cornerRadius = 20.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "Timeline Filmstrip",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = strategyCaption,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                    )
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = strategyLabel,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiSettingsColors.TextPrimary,
                    )
                }
            }

            MochiPreviewFrame(
                cornerRadius = 14.dp,
                aspectRatio = 16f / 9f,
            ) {
                val density = LocalDensity.current
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(isPositionEditable) {
                            if (!isPositionEditable) return@pointerInput
                            detectTapGestures { offset ->
                                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                val pct = ((offset.x / widthPx) * 100f).coerceIn(0f, 100f)
                                onScrubPercent(pct)
                                onScrubFinished()
                            }
                        }
                        .pointerInput(isPositionEditable) {
                            if (!isPositionEditable) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragEnd = { onScrubFinished() },
                                onDragCancel = { onScrubFinished() },
                            ) { change, _ ->
                                change.consume()
                                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                                val pct = ((change.position.x / widthPx) * 100f).coerceIn(0f, 100f)
                                onScrubPercent(pct)
                            }
                        },
                ) {
                    val trackPaddingDp = 12.dp
                    val usableWidthDp = (maxWidth - trackPaddingDp * 2).coerceAtLeast(1.dp)
                    val indicatorXPx = with(density) { (trackPaddingDp + usableWidthDp * animatedFraction).toPx() }
                    val badgeHalfWidthPx = with(density) { 21.dp.toPx() }
                    val needleHalfWidthPx = with(density) { 1.dp.toPx() }
                    val highlightWindowHalfPx = with(density) { 26.dp.toPx() }
                    val maxWidthPx = with(density) { maxWidth.toPx() }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 10.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        FilmstripSprocketRail()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(horizontal = trackPaddingDp, vertical = 8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MochiSettingsColors.Card)
                                .border(0.75.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(8.dp)),
                        ) {
                            val cellLabels = listOf("0%", "25%", "50%", "75%", "100%")
                            cellLabels.forEachIndexed { index, stamp ->
                                val isActiveCell = (animatedFraction * 4f).roundToInt() == index
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = if (isActiveCell) {
                                                    listOf(Color(0xFF232734), Color(0xFF151821))
                                                } else {
                                                    listOf(Color(0xFF171920), Color(0xFF101217))
                                                },
                                            ),
                                        )
                                        .then(
                                            if (index < cellLabels.lastIndex) {
                                                Modifier.border(
                                                    width = 0.6.dp,
                                                    color = MochiSettingsColors.BorderSubtle,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        ),
                                ) {
                                    Text(
                                        text = stamp,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(horizontal = 6.dp, vertical = 5.dp),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = if (isActiveCell) MochiSettingsColors.TextPrimary else MochiSettingsColors.TextMuted,
                                    )
                                }
                            }
                        }

                        FilmstripSprocketRail()
                    }

                    // Active sampling window highlight tracking the animated scrub position
                    val clampedHighlightX = (indicatorXPx - highlightWindowHalfPx)
                        .coerceIn(0f, (maxWidthPx - highlightWindowHalfPx * 2f).coerceAtLeast(0f))
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(clampedHighlightX.roundToInt(), 0) }
                            .align(Alignment.CenterStart)
                            .width(52.dp)
                            .fillMaxHeight()
                            .padding(vertical = 26.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .border(
                                width = 1.dp,
                                color = MochiSettingsColors.AccentWhite.copy(alpha = if (isPositionEditable) 0.32f else 0.22f),
                                shape = RoundedCornerShape(6.dp),
                            ),
                    )

                    // Crisp animated white scrub indicator needle
                    val needleX = (indicatorXPx - needleHalfWidthPx).coerceIn(0f, (maxWidthPx - needleHalfWidthPx * 2f).coerceAtLeast(0f))
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(needleX.roundToInt(), 0) }
                            .width(2.dp)
                            .fillMaxHeight()
                            .padding(vertical = 18.dp)
                            .background(MochiSettingsColors.AccentWhite),
                    )

                    // Top percentage tag riding cleanly above the scrub needle
                    val badgeX = (indicatorXPx - badgeHalfWidthPx)
                        .coerceIn(0f, (maxWidthPx - badgeHalfWidthPx * 2f).coerceAtLeast(0f))
                    Surface(
                        modifier = Modifier
                            .offset { IntOffset(badgeX.roundToInt(), 0) }
                            .padding(top = 4.dp)
                            .alpha(if (isPositionEditable) 1f else 0.85f),
                        shape = RoundedCornerShape(6.dp),
                        color = MochiSettingsColors.AccentWhite,
                    ) {
                        Text(
                            text = "${(animatedFraction * 100f).roundToInt()}%",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MochiSettingsColors.Canvas,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FilmstripSprocketRail() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        repeat(10) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(5.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(MochiSettingsColors.Row),
            )
        }
    }
}

private sealed interface ThumbnailPreferenceChange {
    data class Strategy(val strategy: ThumbnailGenerationStrategy) : ThumbnailPreferenceChange
    data class FramePosition(val position: Float) : ThumbnailPreferenceChange
}

@PreviewLightDark
@Composable
private fun ThumbnailPreferencesScreenPreview() {
    KryptonPlayerTheme {
        ThumbnailPreferencesContent(
            uiState = ThumbnailPreferencesUiState(),
            onNavigateUp = {},
            onEvent = {},
        )
    }
}
