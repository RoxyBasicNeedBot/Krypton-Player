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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.LyricsConfig
import dev.roxy.kryptonplayer.core.model.LyricsInlinePosition
import dev.roxy.kryptonplayer.core.model.LyricsProviderOption
import dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode
import dev.roxy.kryptonplayer.core.ui.components.CancelButton
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.components.NextDialog
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardHeight
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseCardTitle
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomisePreviewFrame
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseTextInset
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingEntry
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubPageMargin
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCaptionStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCardLabelStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochyCardValueStyle
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochyTextStyle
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
    "of course, what do you mean",
)

private val LabCardShape = RoundedCornerShape(22.dp)
private val StylePreviewWidth = 148.dp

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
            LyricsModeOption("V2", "Synced Line", "Smooth synced line progression"),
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
    val haptic = LocalHapticFeedback.current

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

    MochySubSettingsScaffold(
        title = "Lyrics",
        onBack = onNavigateUp,
    ) {
        Text(
            text = "Display style, focus blur, typography, and online lyric providers.",
            style = mochyTextStyle(14f, FontWeight.Medium, MochySubColors.Muted, -0.1f),
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        Spacer(modifier = Modifier.height(20.dp))

        // --- Section 1: Display Style Carousel ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("lyrics_style", cornerRadius = 22.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 2.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Display style",
                    style = mochyTextStyle(17f, FontWeight.Bold),
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MochySubColors.GroupCard)
                        .clickable {
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.MODE))
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Compare all",
                        style = mochyTextStyle(11.5f, FontWeight.SemiBold, Color.White.copy(alpha = 0.85f), -0.1f),
                    )
                }
            }

            HorizontalPager(
                state = pagerState,
                contentPadding = PaddingValues(start = MochySubPageMargin, end = MochySubPageMargin + 18.dp),
                pageSpacing = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .bleedHorizontally(MochySubPageMargin),
            ) { pageIndex ->
                val mode = modes[pageIndex]
                LyricsModeCarouselCard(
                    mode = mode,
                    isSelected = prefs.lyricsMode == mode.key,
                    lineBlurEnabled = prefs.lyricsLineBlur,
                    onSelect = {
                        if (prefs.lyricsMode != mode.key) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsMode(mode.key))
                        }
                    },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Swipe to browse · tap a style to apply",
                    style = mochyCaptionStyle(),
                    modifier = Modifier.padding(start = 2.dp),
                )
                LyricsCarouselPageIndicator(
                    pageCount = modes.size,
                    currentPage = pagerState.currentPage,
                )
            }
        }

        Spacer(modifier = Modifier.height(26.dp))

        // --- Section 2: Typography & Behavior ---
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .mochyHighlightTarget("lyrics_typography", cornerRadius = 22.dp),
        ) {
            Text(
                text = "Typography & behavior",
                style = mochyTextStyle(17f, FontWeight.Bold),
                modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(MochyCustomiseCardHeight)
                    .clip(LabCardShape)
                    .background(MochySubColors.LabCard),
            ) {
                MochyCustomisePreviewFrame(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    width = StylePreviewWidth,
                    top = 56.dp,
                ) {
                    FocusLineBlurPreview(blurEnabled = prefs.lyricsLineBlur)
                }
                MochyCustomiseCardTitle(title = "Focus line blur")
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 16.dp, end = 18.dp),
                ) {
                    MochiSwitch(
                        checked = prefs.lyricsLineBlur,
                        onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsLineBlur) },
                    )
                }
                Text(
                    text = "Subtly blur inactive lines to keep the active lyric in focus",
                    style = mochyCaptionStyle(),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        start = MochyCustomiseTextInset,
                        top = 58.dp,
                        end = StylePreviewWidth + 28.dp,
                    ),
                )
                Text(
                    text = if (prefs.lyricsLineBlur) "On" else "Off",
                    style = mochyCardValueStyle(),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = MochyCustomiseTextInset, bottom = 22.dp),
                )
            }

            Spacer(modifier = Modifier.height(11.dp))

            MochyBareSliderCard(
                title = "Text size",
                valueText = "${prefs.lyricsTextSize}sp",
                startLabel = "14sp",
                endLabel = "36sp",
                fraction = ((prefs.lyricsTextSize.toFloat().coerceIn(14f, 36f) - 14f) / 22f),
                onFractionChange = { f ->
                    val next = (14f + f * 22f).roundToInt().coerceIn(14, 36)
                    onEvent(LyricsPreferencesUiEvent.UpdateLyricsTextSize(next))
                },
            )

            Spacer(modifier = Modifier.height(11.dp))

            MochyBareSliderCard(
                title = "Line spacing",
                valueText = String.format(Locale.US, "%.1fx", prefs.lyricsLineSpacing),
                startLabel = "1.0x",
                endLabel = "2.2x",
                fraction = ((prefs.lyricsLineSpacing.coerceIn(1.0f, 2.2f) - 1.0f) / 1.2f),
                onFractionChange = { f ->
                    val raw = (1.0f + f * 1.2f).coerceIn(1.0f, 2.2f)
                    val snapped = (raw * 10f).roundToInt() / 10f
                    onEvent(LyricsPreferencesUiEvent.UpdateLyricsLineSpacing(snapped))
                },
            )

            Spacer(modifier = Modifier.height(14.dp))

            MochySettingsSection(
                title = null,
                items = listOf(
                    mochySwitchEntry(
                        key = "auto_scroll",
                        title = "Auto Scroll",
                        description = "Automatically keep current playing line centered",
                        iconRes = SettingsR.drawable.mochy10_lyrics,
                        checked = prefs.lyricsAutoScroll,
                        onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsAutoScroll) },
                    ),
                    mochySwitchEntry(
                        key = "click_to_seek",
                        title = "Click to Seek",
                        description = "Tap any lyric line to immediately jump player to that position",
                        iconRes = SettingsR.drawable.mochy10_speed,
                        checked = prefs.lyricsClickToSeek,
                        onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsClickToSeek) },
                    ),
                ),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // --- Section 2.5: In-Video Side Overlay & Translation ---
        val selectedProvider = LyricsProviderOption.fromId(prefs.lyricsProvider)
        val selectedSecondary = LyricsSecondaryMode.fromId(prefs.lyricsSecondaryMode)
        val selectedPosition = LyricsInlinePosition.fromId(prefs.lyricsInlinePosition)
        val selectedLines = prefs.lyricsInlineLineCount.coerceIn(
            LyricsConfig.MIN_INLINE_LINES,
            LyricsConfig.MAX_INLINE_LINES,
        )
        val clampedOffset = prefs.lyricsSyncOffset.coerceIn(
            LyricsConfig.MIN_OFFSET_MS,
            LyricsConfig.MAX_OFFSET_MS,
        )

        MochySettingsSection(
            title = "In-video overlay & translation",
            items = listOf(
                mochySwitchEntry(
                    key = "lyrics_enabled",
                    title = "In-Video Lyrics",
                    description = "Show compact corner lyrics directly over playing video",
                    iconRes = SettingsR.drawable.mochy10_lyrics,
                    checked = prefs.lyricsEnabled,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsEnabled) },
                ),
                MochySettingEntry(
                    key = "inline_position",
                    title = "Side Position",
                    description = selectedPosition.displayName,
                    iconRes = SettingsR.drawable.mochy10_tune,
                    onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.INLINE_POSITION)) },
                ),
                MochySettingEntry(
                    key = "inline_lines",
                    title = "Visible Lines",
                    description = if (selectedLines == 1) "1 line" else "$selectedLines lines",
                    iconRes = SettingsR.drawable.mochy10_lyrics,
                    onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.INLINE_LINES)) },
                ),
                MochySettingEntry(
                    key = "secondary_mode",
                    title = "Lyrics Translation / Romanization",
                    description = selectedSecondary.displayName,
                    iconRes = SettingsR.drawable.mochy10_sparks,
                    onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.SECONDARY_MODE)) },
                ),
                MochySettingEntry(
                    key = "translation_lang",
                    title = "Translation Language",
                    description = LyricsConfig.languageLabel(prefs.lyricsTranslationTargetLang),
                    iconRes = SettingsR.drawable.mochy10_cloud,
                    onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.TRANSLATION_LANG)) },
                ),
                mochySwitchEntry(
                    key = "romanize_as_main",
                    title = "Romanized as Main Line",
                    description = "Swap pronunciation line into the main karaoke slot",
                    iconRes = SettingsR.drawable.mochy10_sparks,
                    checked = prefs.lyricsRomanizeAsMain,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsRomanizeAsMain) },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(6.dp))

        MochyBareSliderCard(
            title = "Lyrics sync offset",
            valueText = if (clampedOffset > 0) "+${clampedOffset}ms" else "${clampedOffset}ms",
            startLabel = "-10s",
            endLabel = "+10s",
            fraction = ((clampedOffset - LyricsConfig.MIN_OFFSET_MS).toFloat() /
                (LyricsConfig.MAX_OFFSET_MS - LyricsConfig.MIN_OFFSET_MS).toFloat()).coerceIn(0f, 1f),
            onFractionChange = { f ->
                val raw = LyricsConfig.MIN_OFFSET_MS + f * (LyricsConfig.MAX_OFFSET_MS - LyricsConfig.MIN_OFFSET_MS)
                val snapped = ((raw / 50f).roundToInt() * 50).coerceIn(
                    LyricsConfig.MIN_OFFSET_MS,
                    LyricsConfig.MAX_OFFSET_MS,
                )
                onEvent(LyricsPreferencesUiEvent.UpdateLyricsSyncOffset(snapped))
            },
        )

        Spacer(modifier = Modifier.height(8.dp))

        // --- Section 3: Online Providers (Mochi Music multi-provider stack) ---
        MochySettingsSection(
            title = "Online providers",
            modifier = Modifier.mochyHighlightTarget("lyrics_providers", cornerRadius = 28.dp),
            items = listOf(
                MochySettingEntry(
                    key = "default_provider",
                    title = "Default Lyrics Provider",
                    description = "${selectedProvider.displayName} · ${selectedProvider.subtitle}",
                    iconRes = SettingsR.drawable.mochy10_tune,
                    onClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.PROVIDER)) },
                ),
                mochySwitchEntry(
                    key = "better_lyrics",
                    title = "BetterLyrics (Apple Music TTML)",
                    description = "Word-synced TTML lyrics with translations & romanizations",
                    iconRes = SettingsR.drawable.mochy10_sparks,
                    checked = prefs.enableBetterLyrics,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleBetterLyrics) },
                ),
                mochySwitchEntry(
                    key = "unison",
                    title = "Unison",
                    description = "Better Lyrics crowdsourced synced database",
                    iconRes = SettingsR.drawable.mochy10_cloud,
                    checked = prefs.enableUnison,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleUnison) },
                ),
                mochySwitchEntry(
                    key = "youly_plus",
                    title = "YouLyPlus (LyricsPlus v2)",
                    description = "Races LyricsPlus mirrors for word-timed syllables",
                    iconRes = SettingsR.drawable.mochy10_speed,
                    checked = prefs.enableYouLyPlus,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleYouLyPlus) },
                ),
                mochySwitchEntry(
                    key = "lrc_red",
                    title = "lrc.red",
                    description = "ISRC-matched TTML synced lyrics catalog",
                    iconRes = SettingsR.drawable.mochy10_sparks,
                    checked = prefs.enableLrcRed,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLrcRed) },
                ),
                mochySwitchEntry(
                    key = "lrclib",
                    title = "LRCLIB",
                    description = "Open-source synced & plain library with duration matching",
                    iconRes = SettingsR.drawable.mochy10_download,
                    checked = prefs.enableLrcLib,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLrcLib) },
                ),
                mochySwitchEntry(
                    key = "deezer",
                    title = "Deezer",
                    description = "Anonymous GraphQL word & line synced lyrics",
                    iconRes = SettingsR.drawable.mochy10_lyrics,
                    checked = prefs.enableDeezer,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleDeezer) },
                ),
                mochySwitchEntry(
                    key = "netease",
                    title = "NetEase Cloud Music",
                    description = "YRC word-sync, LRC, native romalrc & tlyric",
                    iconRes = SettingsR.drawable.mochy10_cloud,
                    checked = prefs.enableNetEase,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleNetEase) },
                ),
                mochySwitchEntry(
                    key = "qq_music",
                    title = "QQ Music",
                    description = "Desktop Base64 LRC catalog",
                    iconRes = SettingsR.drawable.mochy10_lyrics,
                    checked = prefs.enableQQMusic,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleQQMusic) },
                ),
                mochySwitchEntry(
                    key = "kugou",
                    title = "KuGou Music",
                    description = "Hash & keyword LRC search with duration filter",
                    iconRes = SettingsR.drawable.mochy10_lyrics,
                    checked = prefs.enableKugou,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleKuGou) },
                ),
                mochySwitchEntry(
                    key = "lyrics_ovh",
                    title = "Lyrics.ovh",
                    description = "Plain-text fallback when no synced source matches",
                    iconRes = SettingsR.drawable.mochy10_download,
                    checked = prefs.enableLyricsOvh,
                    onCheckedChange = { onEvent(LyricsPreferencesUiEvent.ToggleLyricsOvh) },
                ),
            ),
        )

        // --- Section 4: Cache & Storage ---
        MochySettingsSection(
            title = "Cache & storage",
            items = listOf(
                MochySettingEntry(
                    key = "clear_lyrics_cache",
                    title = "Clear Lyrics Cache",
                    description = if (uiState.cacheCount > 0) {
                        "${uiState.cacheCount} cached lyrics stored · Tap to clear"
                    } else {
                        "Clear in-memory and temporary downloaded lyrics cache"
                    },
                    iconRes = SettingsR.drawable.mochy10_delete,
                    onClick = {
                        onEvent(LyricsPreferencesUiEvent.ShowDialog(LyricsPreferenceDialog.CLEAR_CACHE))
                    },
                    trailingContent = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MochySubColors.SubPill)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (uiState.cacheCount > 0) "${uiState.cacheCount}" else "Empty",
                                    style = mochyTextStyle(
                                        11f,
                                        FontWeight.SemiBold,
                                        if (uiState.cacheCount > 0) Color.White else MochySubColors.Muted,
                                        0f,
                                    ),
                                )
                            }
                            Icon(
                                painter = painterResource(id = SettingsR.drawable.mochy10_navigate_next),
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                ),
            ),
        )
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

        LyricsPreferenceDialog.PROVIDER -> {
            OptionsDialog(
                text = "Default Lyrics Provider",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(LyricsProviderOption.entries) { option ->
                    RadioTextButton(
                        text = "${option.displayName}\n${option.subtitle}",
                        selected = LyricsProviderOption.fromId(prefs.lyricsProvider) == option,
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsProvider(option.id))
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    )
                }
            }
        }

        LyricsPreferenceDialog.SECONDARY_MODE -> {
            OptionsDialog(
                text = "Translation / Romanization",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(LyricsSecondaryMode.entries) { mode ->
                    RadioTextButton(
                        text = mode.displayName,
                        selected = LyricsSecondaryMode.fromId(prefs.lyricsSecondaryMode) == mode,
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsSecondaryMode(mode.id))
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    )
                }
            }
        }

        LyricsPreferenceDialog.TRANSLATION_LANG -> {
            OptionsDialog(
                text = "Translation Language",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(LyricsConfig.TRANSLATION_LANGUAGES) { (label, code) ->
                    RadioTextButton(
                        text = label,
                        selected = prefs.lyricsTranslationTargetLang.equals(code, ignoreCase = true),
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsTranslationLang(code))
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    )
                }
            }
        }

        LyricsPreferenceDialog.INLINE_POSITION -> {
            OptionsDialog(
                text = "In-Video Side Position",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(LyricsInlinePosition.entries) { pos ->
                    RadioTextButton(
                        text = pos.displayName,
                        selected = LyricsInlinePosition.fromId(prefs.lyricsInlinePosition) == pos,
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsInlinePosition(pos.id))
                            onEvent(LyricsPreferencesUiEvent.ShowDialog(null))
                        },
                    )
                }
            }
        }

        LyricsPreferenceDialog.INLINE_LINES -> {
            OptionsDialog(
                text = "In-Video Visible Lines",
                onDismissClick = { onEvent(LyricsPreferencesUiEvent.ShowDialog(null)) },
            ) {
                items(LyricsConfig.INLINE_LINE_CHOICES) { count ->
                    RadioTextButton(
                        text = if (count == 1) "1 line (active only)" else if (count == 2) "2 lines (default corner style)" else "$count lines",
                        selected = prefs.lyricsInlineLineCount.coerceIn(LyricsConfig.MIN_INLINE_LINES, LyricsConfig.MAX_INLINE_LINES) == count,
                        onClick = {
                            onEvent(LyricsPreferencesUiEvent.UpdateLyricsInlineLineCount(count))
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
                        Text(text = "Clear", color = MochySubColors.Danger)
                    }
                },
            )
        }

        else -> Unit
    }
}

private fun Modifier.bleedHorizontally(margin: Dp): Modifier = layout { measurable, constraints ->
    val extra = (margin * 2).roundToPx()
    val widened = if (constraints.hasBoundedWidth) {
        constraints.copy(
            minWidth = (constraints.minWidth + extra).coerceAtLeast(0),
            maxWidth = constraints.maxWidth + extra,
        )
    } else {
        constraints
    }
    val placeable = measurable.measure(widened)
    layout(constraints.maxWidth.coerceAtLeast(0), placeable.height) {
        placeable.place(-margin.roundToPx(), 0)
    }
}

@Composable
private fun LyricsModeCarouselCard(
    mode: LyricsModeOption,
    isSelected: Boolean,
    lineBlurEnabled: Boolean,
    onSelect: () -> Unit,
) {
    val ringColor by animateColorAsState(
        targetValue = if (isSelected) Color.White.copy(alpha = 0.9f) else Color.Transparent,
        animationSpec = tween(durationMillis = 200),
        label = "lyrics_card_ring",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(MochyCustomiseCardHeight)
            .clip(LabCardShape)
            .background(MochySubColors.LabCard)
            .border(width = 1.6.dp, color = ringColor, shape = LabCardShape)
            .clickable(onClick = onSelect),
    ) {
        MochyCustomisePreviewFrame(
            modifier = Modifier.align(Alignment.BottomEnd),
            width = StylePreviewWidth,
            top = 22.dp,
        ) {
            LyricsModeAnimatedStage(
                modeKey = mode.key,
                lineBlurEnabled = lineBlurEnabled,
            )
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(
                    start = MochyCustomiseTextInset,
                    top = MochyCustomiseTextInset,
                    end = StylePreviewWidth + 24.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_check),
                        contentDescription = null,
                        tint = MochySubColors.IconInk,
                        modifier = Modifier.size(11.dp),
                    )
                }
            }
            Text(
                text = "Display style",
                style = mochyCardLabelStyle(),
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(
                    start = MochyCustomiseTextInset,
                    end = StylePreviewWidth + 24.dp,
                    bottom = 22.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = mode.label,
                style = mochyCardValueStyle().copy(fontSize = 24.sp, lineHeight = 26.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = mode.description,
                style = mochyCaptionStyle(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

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
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 14.dp),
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

@Composable
private fun EnhancedKaraokePreviewLines(
    activeLineIndex: Int,
    lineProgress: Float,
    lineBlurEnabled: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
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
                                            Color.White.copy(alpha = 0.12f),
                                            Color.Transparent,
                                        ),
                                        center = Offset(size.width / 2f, size.height / 2f),
                                        radius = (size.width * 0.45f).coerceAtLeast(1f),
                                    ),
                                )
                            }
                        },
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 2,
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
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SyncedLineByLinePreviewLines(activeLineIndex: Int) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PreviewLyricsLines.forEachIndexed { index, line ->
            val isActive = index == activeLineIndex
            val textColor by animateColorAsState(
                targetValue = if (isActive) Color.White else MochySubColors.Muted,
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
                    fontSize = if (isActive) 11.5.sp else 10.5.sp,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                ),
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PlainLyricsPreviewLines() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PreviewLyricsLines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Normal,
                    ),
                    color = Color.White.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Box(
            modifier = Modifier
                .width(3.dp)
                .height(64.dp)
                .clip(CircleShape)
                .background(MochySubColors.Track),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.65f)),
            )
        }
    }
}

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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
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
                                Color.White.copy(alpha = 0.1f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width / 2f, size.height / 2f),
                            radius = (size.width * 0.55f).coerceAtLeast(1f),
                        ),
                    )
                }
            },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(
                    color = Color.White.copy(alpha = 0.35f),
                    blurRadius = 10f,
                ),
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )

        FocusPreviewNeighborLine(
            text = PreviewLyricsLines[2],
            alpha = neighborAlpha,
            blurModifier = neighborBlurModifier,
        )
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
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        ),
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun LyricsCarouselPageIndicator(
    pageCount: Int,
    currentPage: Int,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val isCurrent = index == currentPage
            val width by animateDpAsState(
                targetValue = if (isCurrent) 16.dp else 5.dp,
                animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
                label = "pager_dot_width_$index",
            )
            Box(
                modifier = Modifier
                    .height(5.dp)
                    .width(width.coerceAtLeast(2.dp))
                    .clip(CircleShape)
                    .background(
                        if (isCurrent) Color.White else MochySubColors.Muted.copy(alpha = 0.45f),
                    ),
            )
        }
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
