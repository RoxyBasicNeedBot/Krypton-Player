package dev.roxy.kryptonplayer.settings.screens.thumbnail

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardTitle
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseTextInset
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochyStorageActionButton
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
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

@Composable
private fun ThumbnailPreferencesContent(
    uiState: ThumbnailPreferencesUiState,
    onNavigateUp: () -> Unit,
    onEvent: (ThumbnailPreferencesEvent) -> Unit,
) {
    val preferences = uiState.preferences
    val haptic = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }
    var frameSliderValue by rememberSaveable { mutableFloatStateOf(preferences.thumbnailFramePosition * 100f) }
    var pendingChange by remember { mutableStateOf<ThumbnailPreferenceChange?>(null) }
    var lastTick by remember { mutableIntStateOf((preferences.thumbnailFramePosition * 20f).roundToInt()) }

    LaunchedEffect(preferences.thumbnailFramePosition, pendingChange) {
        if (pendingChange == null) {
            frameSliderValue = preferences.thumbnailFramePosition * 100f
            lastTick = (preferences.thumbnailFramePosition * 20f).roundToInt()
        }
    }

    val isPositionEditable = preferences.thumbnailGenerationStrategy != ThumbnailGenerationStrategy.FIRST_FRAME
    val defaultPosition = ApplicationPreferences.DEFAULT_THUMBNAIL_FRAME_POSITION
    val hasPendingPositionChange = abs(frameSliderValue / 100f - preferences.thumbnailFramePosition) > 0.0001f
    val canResetPosition = isPositionEditable &&
        (hasPendingPositionChange || abs(defaultPosition - preferences.thumbnailFramePosition) > 0.0001f)

    val strategyItems = listOf(
        MochySettingEntry(
            key = "First frame",
            title = stringResource(id = R.string.first_frame),
            description = stringResource(id = R.string.first_frame_desc),
            iconRes = SettingsR.drawable.mochy10_play,
            keywords = "first frame opening start zero fast",
            onClick = {
                if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FIRST_FRAME) return@MochySettingEntry
                pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.FIRST_FRAME)
            },
            trailingContent = {
                ThumbnailRadioCircle(
                    selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FIRST_FRAME,
                )
            },
        ),
        MochySettingEntry(
            key = "Frame at position",
            title = stringResource(id = R.string.frame_at_position),
            description = stringResource(id = R.string.frame_at_position_desc),
            iconRes = SettingsR.drawable.mochy10_timer,
            keywords = "frame position percentage custom timestamp scrub",
            onClick = {
                if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE) return@MochySettingEntry
                pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE)
            },
            trailingContent = {
                ThumbnailRadioCircle(
                    selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE,
                )
            },
        ),
        MochySettingEntry(
            key = "Hybrid",
            title = stringResource(id = R.string.hybrid),
            description = stringResource(id = R.string.hybrid_desc),
            iconRes = SettingsR.drawable.mochy10_sparks,
            keywords = "hybrid smart automatic fallback balanced",
            onClick = {
                if (preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.HYBRID) return@MochySettingEntry
                pendingChange = ThumbnailPreferenceChange.Strategy(ThumbnailGenerationStrategy.HYBRID)
            },
            trailingContent = {
                ThumbnailRadioCircle(
                    selected = preferences.thumbnailGenerationStrategy == ThumbnailGenerationStrategy.HYBRID,
                )
            },
        ),
    ).matchingQuery(query)

    val showFramePosition = query.isBlank() || run {
        val terms = query.trim().lowercase().split(' ').filter { it.isNotBlank() }
        val haystack = "frame position slider target percent percentage scrub reset duration thumbnail"
        terms.all { it in haystack }
    }

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.thumbnail_generation),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search thumbnail settings...",
            )
        },
    ) {
        if (query.isBlank()) {
            FrameScrubPreviewCard(
                strategy = preferences.thumbnailGenerationStrategy,
                framePercent = frameSliderValue,
                onScrubPercent = { newPercent -> frameSliderValue = newPercent },
            )
            Spacer(modifier = Modifier.height(18.dp))
        }

        if (query.isNotBlank() && strategyItems.isEmpty() && !showFramePosition) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            MochySettingsSection(
                title = stringResource(id = R.string.thumbnail_generation_strategy),
                items = strategyItems,
                modifier = Modifier.selectableGroup(),
            )

            if (showFramePosition) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .background(MochySubColors.GroupCard),
                ) {
                    MochyCustomiseCardTitle(
                        title = stringResource(R.string.frame_position),
                        canReset = canResetPosition,
                        onReset = {
                            if (abs(defaultPosition - preferences.thumbnailFramePosition) > 0.0001f) {
                                frameSliderValue = defaultPosition * 100f
                                pendingChange = ThumbnailPreferenceChange.FramePosition(defaultPosition)
                            } else {
                                frameSliderValue = defaultPosition * 100f
                            }
                        },
                    )
                    Text(
                        text = stringResource(R.string.frame_position_value, frameSliderValue),
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 12.sp,
                        color = MochySubColors.Muted,
                        modifier = Modifier.padding(horizontal = MochyCustomiseTextInset),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    MochyBareSliderCard(
                        title = "Target position",
                        valueText = "${frameSliderValue.roundToInt()}%",
                        startLabel = "0%",
                        endLabel = "100%",
                        fraction = (frameSliderValue / 100f).coerceIn(0f, 1f),
                        enabled = isPositionEditable,
                        modifier = Modifier.padding(horizontal = 12.dp),
                        onFractionChange = { fraction ->
                            val nextPercent = (fraction * 100f).coerceIn(0f, 100f)
                            val tick = (nextPercent / 5f).roundToInt()
                            if (tick != lastTick) {
                                lastTick = tick
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            frameSliderValue = nextPercent
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }

                AnimatedVisibility(
                    visible = isPositionEditable && hasPendingPositionChange,
                    enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                    exit = shrinkVertically(tween(200)) + fadeOut(tween(180)),
                ) {
                    MochyStorageActionButton(
                        label = "Apply ${frameSliderValue.roundToInt()}% target",
                        detail = "Confirm & rebuild thumbnail cache",
                        modifier = Modifier.padding(top = 12.dp),
                        onClick = {
                            val newPosition = frameSliderValue / 100f
                            if (abs(newPosition - preferences.thumbnailFramePosition) > 0.0001f) {
                                pendingChange = ThumbnailPreferenceChange.FramePosition(newPosition)
                            }
                        },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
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

@Composable
private fun ThumbnailRadioCircle(selected: Boolean) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.Transparent,
        animationSpec = tween(180),
        label = "thumbnail_radio_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.28f),
        animationSpec = tween(180),
        label = "thumbnail_radio_border",
    )

    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(bgColor)
            .border(width = 1.5.dp, color = borderColor, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_check),
                contentDescription = null,
                tint = MochySubColors.IconInk,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

/**
 * Interactive 16:9 monochrome filmstrip preview card showing an animated white scrub indicator
 * gliding smoothly to the selected frame target percentage.
 */
@Composable
private fun FrameScrubPreviewCard(
    strategy: ThumbnailGenerationStrategy,
    framePercent: Float,
    onScrubPercent: (Float) -> Unit,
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
        ThumbnailGenerationStrategy.FIRST_FRAME -> "First Frame · 0%"
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> "Frame at ${framePercent.roundToInt()}%"
        ThumbnailGenerationStrategy.HYBRID -> "Hybrid · ${framePercent.roundToInt()}%"
    }
    val strategyCaption = when (strategy) {
        ThumbnailGenerationStrategy.FIRST_FRAME -> "Locked to opening keyframe at start of video"
        ThumbnailGenerationStrategy.FRAME_AT_PERCENTAGE -> "Drag timeline or slider below to adjust target frame"
        ThumbnailGenerationStrategy.HYBRID -> "Samples near ${framePercent.roundToInt()}% with fast fallback"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MochySubColors.GroupCard)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Timeline Filmstrip",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = strategyCaption,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MochySubColors.SubPill)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = strategyLabel,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.9f),
                    maxLines = 1,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(20.dp))
                .background(MochySubColors.LabCard),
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
                        }
                    }
                    .pointerInput(isPositionEditable) {
                        if (!isPositionEditable) return@pointerInput
                        detectHorizontalDragGestures { change, _ ->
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(MochySubColors.GroupCard),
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
                                                listOf(MochySubColors.FrameFill, MochySubColors.GroupCard)
                                            } else {
                                                listOf(MochySubColors.LabRow, MochySubColors.LabCard)
                                            },
                                        ),
                                    ),
                            ) {
                                if (index < cellLabels.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterEnd)
                                            .width(0.75.dp)
                                            .fillMaxHeight()
                                            .background(Color.White.copy(alpha = 0.06f)),
                                    )
                                }
                                Text(
                                    text = stamp,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                    fontFamily = JioHotstarFontFamily,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isActiveCell) Color.White else MochySubColors.Muted,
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
                            color = Color.White.copy(alpha = if (isPositionEditable) 0.34f else 0.22f),
                            shape = RoundedCornerShape(6.dp),
                        ),
                )

                // Crisp animated white scrub indicator needle
                val needleX = (indicatorXPx - needleHalfWidthPx)
                    .coerceIn(0f, (maxWidthPx - needleHalfWidthPx * 2f).coerceAtLeast(0f))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(needleX.roundToInt(), 0) }
                        .width(2.dp)
                        .fillMaxHeight()
                        .padding(vertical = 18.dp)
                        .background(Color.White),
                )

                // Top percentage tag riding cleanly above the scrub needle
                val badgeX = (indicatorXPx - badgeHalfWidthPx)
                    .coerceIn(0f, (maxWidthPx - badgeHalfWidthPx * 2f).coerceAtLeast(0f))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(badgeX.roundToInt(), 0) }
                        .padding(top = 4.dp)
                        .alpha(if (isPositionEditable) 1f else 0.85f)
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "${(animatedFraction * 100f).roundToInt()}%",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MochySubColors.Canvas,
                    )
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
                    .background(MochySubColors.Track),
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
