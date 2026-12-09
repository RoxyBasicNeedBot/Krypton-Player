package dev.roxy.kryptonplayer.settings.screens.lyrics

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiEffectCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSliderCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.distinctUntilChanged

private data class LyricsModeOption(
    val key: String,
    val label: String,
    val description: String,
)

private val PreviewLyricsLines = listOf(
    "if i am a stone",
    "would you still love me?",
    "of course, what do you mean my love",
)

@Composable
fun LyricsPreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: LyricsPreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LyricsPreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@Composable
private fun LyricsPreferencesContent(
    uiState: LyricsPreferencesUiState,
    onEvent: (LyricsPreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val prefs = uiState.preferences
    val modes = remember {
        listOf(
            LyricsModeOption("ENHANCED", "Live Karaoke", "Word-by-word glow & depth blur"),
            LyricsModeOption("V2", "Synced Line-by-Line", "Smooth synced line progression"),
            LyricsModeOption("PLAIN", "Plain Text", "Calm static full-song lyrics"),
        )
    }

    val selectedModeIndex = remember(prefs.lyricsMode, modes) {
        modes.indexOfFirst { it.key == prefs.lyricsMode }.let { if (it >= 0) it else 0 }
    }
    val pagerState = rememberPagerState(
        initialPage = selectedModeIndex,
        pageCount = { modes.size },
    )
    val latestModeKey by rememberUpdatedState(prefs.lyricsMode)

    // Keep HorizontalPager synchronized when selection changes via tap or dialog.
    LaunchedEffect(selectedModeIndex) {
        if (pagerState.currentPage != selectedModeIndex) {
            pagerState.animateScrollToPage(selectedModeIndex)
        }
    }

    // Emit mode update when user finishes swiping to a neighboring style card.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                val modeKey = modes.getOrNull(settledPage)?.key ?: return@collect
                if (modeKey != latestModeKey) {
                    onEvent(LyricsPreferencesUiEvent.UpdateLyricsMode(modeKey))
                }
            }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MochiSettingsColors.Canvas),
    ) {
        MochiSubScreenTopBar(
            title = "Lyrics",
            subtitle = "Display style, glow focus & providers",
            onNavigateUp = onNavigateUp,
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 620.dp)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 32.dp),
            ) {
                val activeModeLabel = modes.getOrNull(selectedModeIndex)?.label ?: "Live Karaoke"
                MochiCategoryHeroCard(
                    lottieRes = R.raw.anim_lyrics_yin_yang,
                    title = "Live Lyrics Studio",
                    subtitle = "Synced karaoke glow, focus line blur & multi-provider lookup",
                    badges = buildList {
                        add(activeModeLabel)
                        add("${prefs.lyricsTextSize}sp")
                        if (prefs.lyricsLineBlur) add("Focus Blur")
                    },
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
                )

                // --- Section 1: Lyrics Mode Carousel ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("lyrics_style", cornerRadius = 22.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MochiSectionLabel(text = "Display Style")
                        Surface(
                            modifier = Modifier.padding(top = 8.dp),
                            shape = RoundedCornerShape(10.dp),
                            color = MochiSettingsColors.CardElevated,
                            border = BorderStroke(0.65.dp, MochiSettingsColors.BorderSubtle),
                            onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.MODE)) },
                        ) {
                            Text(
                                text = "Compare All",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = MochiSettingsColors.TextSecondary,
                            )
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 24.dp),
                        pageSpacing = 12.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) { pageIndex ->
                        val mode = modes[pageIndex]
                        LyricsModeCarouselCard(
                            mode = mode,
                            isSelected = prefs.lyricsMode == mode.key,
                            lineBlurEnabled = prefs.lyricsLineBlur,
                            onSelect = { onEvent(LyricsPreferencesUiEvent.UpdateLyricsMode(mode.key)) },
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    LyricsCarouselPageIndicator(
                        pageCount = modes.size,
                        currentPage = pagerState.currentPage,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // --- Section 2: Typography & Behavior ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .mochyHighlightTarget("lyrics_typography", cornerRadius = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MochiSectionLabel(text = "Typography & Behavior")

                    MochiEffectCard(
                        title = "Focus Line Blur",
                        subtitle = "Subtly blur inactive lines for an atmospheric karaoke experience",
                        badge = if (prefs.lyricsLineBlur) "Active" else null,
                        enabled = prefs.lyricsLineBlur,
                        onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsLineBlur) },
                        preview = {
                            FocusLineBlurPreview(blurEnabled = prefs.lyricsLineBlur)
                        },
                    )

                    MochiSliderCard(
                        title = "Text Size",
                        subtitle = "Adjust lyric typography scale in the player",
                        valueText = "${prefs.lyricsTextSize}sp",
                        value = prefs.lyricsTextSize.toFloat().coerceIn(14f, 36f),
                        valueRange = 14f..36f,
                        minLabel = "14sp",
                        maxLabel = "36sp",
                        onValueChange = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsTextSize(it.roundToInt()))
                        },
                    )

                    MochiSliderCard(
                        title = "Line Spacing",
                        subtitle = "Vertical breathing room between lyric lines",
                        valueText = String.format(Locale.US, "%.1fx", prefs.lyricsLineSpacing),
                        value = prefs.lyricsLineSpacing.coerceIn(1.0f, 2.2f),
                        valueRange = 1.0f..2.2f,
                        minLabel = "1.0x",
                        maxLabel = "2.2x",
                        onValueChange = {
                            val snapped = (it * 10f).roundToInt() / 10f
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsLineSpacing(snapped))
                        },
                    )

                    MochiSettingsCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MochiLyricsToggleRow(
                                title = "Auto Scroll",
                                subtitle = "Automatically keep current playing line centered",
                                icon = NextIcons.Star,
                                checked = prefs.lyricsAutoScroll,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsAutoScroll) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "Click to Seek",
                                subtitle = "Tap any lyric line to immediately jump player to that position",
                                icon = NextIcons.Speed,
                                checked = prefs.lyricsClickToSeek,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsClickToSeek) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "Romanize Lyrics",
                                subtitle = "Show phonetic reading for Japanese, Korean, Chinese & Hindi songs",
                                icon = NextIcons.Language,
                                checked = prefs.lyricsRomanize,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsRomanize) },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // --- Section 3: Online Providers ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .mochyHighlightTarget("lyrics_providers", cornerRadius = 20.dp),
                ) {
                    MochiSectionLabel(text = "Online Lyrics Providers")

                    MochiSettingsCard {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MochiLyricsToggleRow(
                                title = "BetterLyrics (QQ / Kugou HD)",
                                subtitle = "High-precision word-by-word synced TTML karaoke lyrics",
                                icon = NextIcons.Cloud,
                                checked = prefs.enableBetterLyrics,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleBetterLyrics) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "LRCLIB Provider",
                                subtitle = "Extensive open-source community synced lyrics library",
                                icon = NextIcons.DownloadVector,
                                checked = prefs.enableLrcLib,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleLrcLib) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "KuGou Music",
                                subtitle = "Massive Asian and international music synced lyrics catalog",
                                icon = NextIcons.Music,
                                checked = prefs.enableKugou,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleKuGou) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "Paxsenix (Apple Music / Spotify)",
                                subtitle = "Direct Apple Music & Spotify synced lyrics mirror",
                                icon = NextIcons.Tune,
                                checked = prefs.enablePaxsenix,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.TogglePaxsenix) },
                            )
                            HorizontalDivider(
                                thickness = 0.6.dp,
                                color = MochiSettingsColors.Divider,
                            )
                            MochiLyricsToggleRow(
                                title = "NetEase Cloud Music",
                                subtitle = "Comprehensive Asian pop & international synced lyrics",
                                icon = NextIcons.History,
                                checked = prefs.enableNetEase,
                                onToggle = { onEvent(LyricsPreferencesUiEvent.ToggleNetEase) },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // --- Section 4: Cache & Storage ---
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    MochiSectionLabel(text = "Cache & Storage")

                    MochiSettingsCard {
                        LyricsRowLayout(
                            title = "Clear Lyrics Cache",
                            subtitle = if (uiState.cacheCount > 0) {
                                "${uiState.cacheCount} cached lyrics stored · Tap to clear"
                            } else {
                                "Clear in-memory and temporary downloaded lyrics cache"
                            },
                            icon = NextIcons.Delete,
                            onClick = {
                                onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.CLEAR_CACHE))
                            },
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MochiSettingsColors.Row,
                                border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                            ) {
                                Text(
                                    text = if (uiState.cacheCount > 0) "${uiState.cacheCount}" else "Empty",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = if (uiState.cacheCount > 0) {
                                        MochiSettingsColors.TextPrimary
                                    } else {
                                        MochiSettingsColors.TextMuted
                                    },
                                )
                            }

                            Icon(
                                painter = painterResource(id = R.drawable.mochy_chevron_right),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    when (uiState.showDialog) {
        LyricsPreferenceDialog.MODE -> {
            OptionsDialog(
                text = "Lyrics Display Mode",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(modes) { mode ->
                    RadioTextButton(
                        text = "${mode.label}\n${mode.description}",
                        selected = prefs.lyricsMode == mode.key,
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsMode(mode.key))
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    )
                }
            }
        }

        LyricsPreferenceDialog.CLEAR_CACHE -> {
            NextDialog(
                onDismissRequest = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
                title = { Text(text = "Clear Lyrics Cache") },
                content = {
                    val cacheLabel = if (uiState.cacheCount > 0) {
                        " (${uiState.cacheCount} entries)"
                    } else {
                        ""
                    }
                    Text(
                        text = "Are you sure you want to clear all cached lyrics$cacheLabel? They will be re-fetched when playing media.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                dismissButton = {
                    CancelButton(onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) })
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.ClearLyricsCache)
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    ) {
                        Text(text = "Clear", color = MaterialTheme.colorScheme.error)
                    }
                },
            )
        }

        else -> Unit
    }
}

/**
 * Mochi Music carousel card showing the display mode title, selection state ring,
 * and an animated live miniature lyrics stage inside [MochiPreviewFrame].
 */
@Composable
private fun LyricsModeCarouselCard(
    mode: LyricsModeOption,
    isSelected: Boolean,
    lineBlurEnabled: Boolean,
    onSelect: () -> Unit,
) {
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) Color.White else MochiSettingsColors.Border,
        animationSpec = tween(durationMillis = 200),
        label = "lyrics_card_border",
    )
    val containerColor by animateColorAsState(
        targetValue = if (isSelected) MochiSettingsColors.CardElevated else MochiSettingsColors.Card,
        animationSpec = tween(durationMillis = 200),
        label = "lyrics_card_container",
    )
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.985f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "lyrics_card_scale",
    )

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(22.dp),
        color = containerColor,
        border = BorderStroke(
            width = if (isSelected) 2.dp else 0.75.dp,
            color = borderColor,
        ),
        onClick = onSelect,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = mode.label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = mode.description,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = NextIcons.Check,
                            contentDescription = null,
                            tint = MochiSettingsColors.Canvas,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .border(1.2.dp, MochiSettingsColors.Border, CircleShape),
                    )
                }
            }

            MochiPreviewFrame(
                cornerRadius = 14.dp,
                showBottomFade = true,
            ) {
                LyricsModeAnimatedStage(
                    modeKey = mode.key,
                    lineBlurEnabled = lineBlurEnabled,
                )
            }
        }
    }
}

/**
 * Renders the animated miniature lyrics preview tailored for each mode (`ENHANCED`, `V2`, or `PLAIN`).
 */
@Composable
private fun LyricsModeAnimatedStage(
    modeKey: String,
    lineBlurEnabled: Boolean,
) {
    val transition = rememberInfiniteTransition(label = "lyrics_stage_$modeKey")
    val cycleProgress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lyrics_cycle_$modeKey",
    )

    val activeLineIndex = (cycleProgress * 3f).toInt().coerceIn(0, 2)
    val lineSegmentProgress = ((cycleProgress * 3f) % 1f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(126.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (modeKey) {
            "ENHANCED" -> EnhancedKaraokePreviewLines(
                activeLineIndex = activeLineIndex,
                lineProgress = lineSegmentProgress,
                lineBlurEnabled = lineBlurEnabled,
            )

            "V2" -> SyncedLineByLinePreviewLines(activeLineIndex = activeLineIndex)

            else -> PlainLyricsPreviewLines()
        }
    }
}

/**
 * Live karaoke miniature preview: word-by-word white glow sweep on the active line
 * and subtle depth-of-field blur on inactive lines when [lineBlurEnabled] is true.
 */
@Composable
private fun EnhancedKaraokePreviewLines(
    activeLineIndex: Int,
    lineProgress: Float,
    lineBlurEnabled: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PreviewLyricsLines.forEachIndexed { index, line ->
            val isActive = index == activeLineIndex
            val scale by animateFloatAsState(
                targetValue = if (isActive) 1.04f else 0.94f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessLow),
                label = "karaoke_line_scale_$index",
            )
            val inactiveAlpha = when {
                isActive -> 1f
                lineBlurEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> 0.34f
                lineBlurEnabled -> 0.26f
                else -> 0.56f
            }
            val targetBlur = if (!isActive && lineBlurEnabled) 2.dp else 0.dp
            val animatedBlur by animateDpAsState(
                targetValue = targetBlur,
                animationSpec = tween(durationMillis = 260),
                label = "karaoke_line_blur_$index",
            )

            val blurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && animatedBlur > 0.dp) {
                Modifier.blur(animatedBlur)
            } else {
                Modifier
            }

            if (isActive) {
                val sweptText = remember(line, lineProgress) {
                    buildWordSweepAnnotatedString(line = line, progress = lineProgress)
                }
                Text(
                    text = sweptText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .drawBehind {
                            if (size.width > 0f) {
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            Color.White.copy(alpha = 0.11f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width / 2f, size.height / 2f),
                                        radius = (size.width * 0.42f).coerceAtLeast(1f),
                                    ),
                                )
                            }
                        },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.1.sp,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = line,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = inactiveAlpha
                        }
                        .then(blurModifier),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Synced line-by-line miniature preview: crisp line highlight stepping vertically without blur.
 */
@Composable
private fun SyncedLineByLinePreviewLines(activeLineIndex: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PreviewLyricsLines.forEachIndexed { index, line ->
            val isActive = index == activeLineIndex
            val textColor by animateColorAsState(
                targetValue = if (isActive) Color.White else MochiSettingsColors.TextMuted,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
                label = "synced_color_$index",
            )
            val scale by animateFloatAsState(
                targetValue = if (isActive) 1.03f else 0.96f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
                label = "synced_scale_$index",
            )
            Text(
                text = line,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = if (isActive) 13.sp else 12.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Static calm full-lyrics miniature preview for Plain Text mode.
 */
@Composable
private fun PlainLyricsPreviewLines() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PreviewLyricsLines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = MochiSettingsColors.TextPrimary.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .width(3.dp)
                .height(66.dp)
                .clip(CircleShape)
                .background(MochiSettingsColors.Row),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(MochiSettingsColors.TextMuted.copy(alpha = 0.65f)),
            )
        }
    }
}

/**
 * Builds an [androidx.compose.ui.text.AnnotatedString] that smoothly illuminates words
 * left-to-right across [line] according to [progress] (0f..1f).
 */
private fun buildWordSweepAnnotatedString(
    line: String,
    progress: Float,
) = buildAnnotatedString {
    val words = line.split(" ")
    val totalWords = words.size.coerceAtLeast(1)
    val dimWhite = Color.White.copy(alpha = 0.34f)

    words.forEachIndexed { index, word ->
        val start = index.toFloat() / totalWords
        val span = 1f / totalWords
        val wordFraction = ((progress - start) / span).coerceIn(0f, 1f)
        val wordColor = lerp(dimWhite, Color.White, wordFraction)

        pushStyle(
            SpanStyle(
                color = wordColor,
                shadow = if (wordFraction > 0.25f) {
                    Shadow(
                        color = Color.White.copy(alpha = 0.55f * wordFraction),
                        blurRadius = 12f,
                    )
                } else {
                    null
                },
            ),
        )
        append(word)
        pop()
        if (index < words.lastIndex) {
            append(" ")
        }
    }
}

/**
 * Live 3-line miniature preview inside the Focus Line Blur [MochiEffectCard] where the center line
 * stays razor sharp while top and bottom neighbors softly blur/dim according to [blurEnabled].
 */
@Composable
private fun FocusLineBlurPreview(blurEnabled: Boolean) {
    val blurDp by animateDpAsState(
        targetValue = if (blurEnabled) 3.dp else 0.dp,
        animationSpec = tween(durationMillis = 280),
        label = "focus_blur_dp",
    )
    val neighborAlpha by animateFloatAsState(
        targetValue = if (blurEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) 0.36f else 0.26f
        } else {
            0.70f
        },
        animationSpec = tween(durationMillis = 280),
        label = "focus_neighbor_alpha",
    )

    val neighborBlurModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
        Modifier.blur(blurDp)
    } else {
        Modifier
    }

    MochiPreviewFrame(
        cornerRadius = 14.dp,
        showBottomFade = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FocusPreviewNeighborLine(
                text = PreviewLyricsLines[0],
                alpha = neighborAlpha,
                blurModifier = neighborBlurModifier,
            )

            Text(
                text = PreviewLyricsLines[1],
                modifier = Modifier.drawBehind {
                    if (size.width > 0f) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = 0.09f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width / 2f, size.height / 2f),
                                radius = (size.width * 0.55f).coerceAtLeast(1f),
                            ),
                        )
                    }
                },
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.35f),
                        blurRadius = 10f,
                    ),
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            FocusPreviewNeighborLine(
                text = PreviewLyricsLines[2],
                alpha = neighborAlpha,
                blurModifier = neighborBlurModifier,
            )
        }
    }
}

@Composable
private fun FocusPreviewNeighborLine(
    text: String,
    alpha: Float,
    blurModifier: Modifier,
) {
    Text(
        text = text,
        modifier = Modifier
            .alpha(alpha)
            .then(blurModifier),
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = MochiSettingsColors.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Compact capsule indicator beneath the lyrics style carousel.
 */
@Composable
private fun LyricsCarouselPageIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val isCurrent = index == currentPage
            val width by animateDpAsState(
                targetValue = if (isCurrent) 18.dp else 6.dp,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "pager_dot_width_$index",
            )
            Box(
                modifier = Modifier
                    .height(5.dp)
                    .width(width.coerceAtLeast(2.dp))
                    .clip(CircleShape)
                    .background(
                        if (isCurrent) Color.White else MochiSettingsColors.TextMuted.copy(alpha = 0.45f),
                    ),
            )
        }
    }
}

/**
 * Shared matte obsidian row layout for toggles and action rows on the Lyrics screen.
 */
@Composable
private fun LyricsRowLayout(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MochiSettingsColors.IconBadge)
                .border(0.65.dp, MochiSettingsColors.BorderSubtle, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MochiSettingsColors.TextPrimary,
                modifier = Modifier.size(19.dp),
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = MochiSettingsColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                ),
                color = MochiSettingsColors.TextSecondary,
            )
        }

        trailing()
    }
}

/**
 * Matte obsidian toggle row used inside grouped [MochiSettingsCard] sections on the Lyrics screen.
 */
@Composable
private fun MochiLyricsToggleRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    LyricsRowLayout(
        title = title,
        subtitle = subtitle,
        icon = icon,
        onClick = onToggle,
    ) {
        MochiSwitch(
            checked = checked,
            onCheckedChange = { onToggle() },
        )
    }
}

@DayNightPreview
@Composable
private fun LyricsPreferencesScreenPreview() {
    KryptonPlayerTheme {
        LyricsPreferencesContent(
            uiState = LyricsPreferencesUiState(cacheCount = 14),
            onEvent = {},
            onNavigateUp = {},
        )
    }
}
