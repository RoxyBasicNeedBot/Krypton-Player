package dev.roxy.kryptonplayer.settings.screens.subtitle

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.Font
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.feature.settings.R as SettingsR
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.composables.settings.MochyBareSliderCard
import dev.roxy.kryptonplayer.settings.composables.settings.MochyCustomiseSegmented
import dev.roxy.kryptonplayer.settings.composables.settings.MochySettingsSection
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubColors
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSearchBar
import dev.roxy.kryptonplayer.settings.composables.settings.MochySubSettingsScaffold
import dev.roxy.kryptonplayer.settings.composables.settings.matchingQuery
import dev.roxy.kryptonplayer.settings.composables.settings.mochyLinkEntry
import dev.roxy.kryptonplayer.settings.composables.settings.mochySwitchEntry
import dev.roxy.kryptonplayer.settings.extensions.name
import dev.roxy.kryptonplayer.settings.utils.LocalesHelper
import java.nio.charset.Charset
import kotlin.math.roundToInt

private const val MIN_SUBTITLE_SIZE = 10
private const val MAX_SUBTITLE_SIZE = 60

@Composable
fun SubtitlePreferencesScreen(
    onNavigateUp: () -> Unit,
    viewModel: SubtitlePreferencesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    SubtitlePreferencesContent(
        uiState = uiState,
        onEvent = viewModel::onEvent,
        onNavigateUp = onNavigateUp,
    )
}

@Composable
private fun SubtitlePreferencesContent(
    uiState: SubtitlePreferencesUiState,
    onEvent: (SubtitlePreferencesUiEvent) -> Unit,
    onNavigateUp: () -> Unit,
) {
    val prefs = uiState.preferences
    val languages = remember { listOf(Pair("None", "")) + LocalesHelper.getAvailableLocales() }
    val charsetResource = stringArrayResource(id = R.array.charsets_list)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var query by rememberSaveable { mutableStateOf("") }

    val translationLanguages = remember {
        listOf(
            "English" to "en",
            "Hindi (हिंदी)" to "hi",
            "Spanish (Español)" to "es",
            "French (Français)" to "fr",
            "Arabic (العربية)" to "ar",
            "German (Deutsch)" to "de",
            "Russian (Русский)" to "ru",
            "Japanese (日本語)" to "ja",
            "Korean (한국어)" to "ko",
            "Portuguese (Português)" to "pt",
            "Italian (Italiano)" to "it",
            "Turkish (Türkçe)" to "tr",
            "Vietnamese (Tiếng Việt)" to "vi",
            "Indonesian (Bahasa)" to "id",
            "Thai (ไทย)" to "th",
            "Tamil (தமிழ்)" to "ta",
            "Telugu (తెలుగు)" to "te",
            "Bengali (বাংলা)" to "bn",
            "Marathi (मराठी)" to "mr",
            "Urdu (اردو)" to "ur",
        )
    }

    val translationEngines = remember {
        listOf(
            "Auto High-Speed (Recommended)" to "auto",
            "Google Cloud Fast GTX" to "google_fast",
            "Google On-Device ML Kit" to "mlkit",
        )
    }

    val fontName = prefs.subtitleFont.name()
    val currentTargetLang = translationLanguages.firstOrNull {
        it.second == prefs.subtitleTranslationTargetLang
    }?.first ?: prefs.subtitleTranslationTargetLang
    val currentEngine = translationEngines.firstOrNull {
        it.second == prefs.subtitleTranslationEngine
    }?.first ?: "Auto High-Speed"

    val playbackItems = listOf(
        mochyLinkEntry(
            key = "Preferred subtitle language",
            title = stringResource(id = R.string.preferred_subtitle_lang),
            value = LocalesHelper.getLocaleDisplayLanguage(prefs.preferredSubtitleLanguage)
                .takeIf { it.isNotBlank() } ?: stringResource(R.string.preferred_subtitle_lang_description),
            iconRes = SettingsR.drawable.mochy10_language,
            keywords = "preferred language locale subtitle track default",
            onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleLanguageDialog)) },
        ),
        mochyLinkEntry(
            key = "Subtitle text encoding",
            title = stringResource(R.string.subtitle_text_encoding),
            value = charsetResource.firstOrNull { it.contains(prefs.subtitleTextEncoding) } ?: prefs.subtitleTextEncoding,
            iconRes = SettingsR.drawable.mochy10_list,
            keywords = "charset encoding utf8 text format srt",
            onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleEncodingDialog)) },
        ),
    ).matchingQuery(query)

    val showPreview = matchesQuery(
        query,
        "live subtitle preview typography font bold backdrop size appearance caption",
    )
    val textSizeTitle = stringResource(id = R.string.subtitle_text_size)
    val showTextSizeSlider = matchesQuery(
        query,
        textSizeTitle,
        "subtitle text size scale font sp appearance",
    )

    val appearanceItems = listOf(
        mochySwitchEntry(
            key = "System caption style",
            title = stringResource(R.string.system_caption_style),
            description = stringResource(R.string.system_caption_style_desc),
            iconRes = SettingsR.drawable.mochy10_settings,
            keywords = "android system caption accessibility style",
            checked = prefs.useSystemCaptionStyle,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleUseSystemCaptionStyle) },
        ),
        mochyLinkEntry(
            key = "Open system caption settings",
            title = "System caption settings",
            value = "Open Android accessibility caption controls",
            iconRes = SettingsR.drawable.mochy10_tune,
            keywords = "android system caption accessibility open settings",
            isSubOption = true,
            visible = prefs.useSystemCaptionStyle,
            onClick = { openSystemCaptionSettings(context) },
        ),
        mochyLinkEntry(
            key = "Subtitle font",
            title = stringResource(id = R.string.subtitle_font),
            value = fontName,
            iconRes = SettingsR.drawable.mochy10_edit,
            keywords = "font typeface serif monospace sans default",
            enabled = !prefs.useSystemCaptionStyle,
            isSubOption = true,
            visible = !prefs.useSystemCaptionStyle,
            onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleFontDialog)) },
        ),
        mochySwitchEntry(
            key = "Subtitle text bold",
            title = stringResource(id = R.string.subtitle_text_bold),
            description = stringResource(id = R.string.subtitle_text_bold_desc),
            iconRes = SettingsR.drawable.mochy10_lyrics,
            keywords = "bold weight text thick typography",
            checked = prefs.subtitleTextBold,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleTextBold) },
            subOptionOf = !prefs.useSystemCaptionStyle,
        ),
        mochySwitchEntry(
            key = "Subtitle background",
            title = stringResource(id = R.string.subtitle_background),
            description = stringResource(id = R.string.subtitle_background_desc),
            iconRes = SettingsR.drawable.mochy10_contrast,
            keywords = "background box backdrop shadow readability",
            checked = prefs.subtitleBackground,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleBackground) },
            subOptionOf = !prefs.useSystemCaptionStyle,
        ),
        mochySwitchEntry(
            key = "Embedded styles",
            title = stringResource(R.string.embedded_styles),
            description = stringResource(R.string.embedded_styles_desc),
            iconRes = SettingsR.drawable.mochy10_sparks,
            keywords = "embedded ass ssa styled subtitles override",
            checked = prefs.applyEmbeddedStyles,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleApplyEmbeddedStyles) },
        ),
    ).matchingQuery(query)

    val onlineItems = listOf(
        mochySwitchEntry(
            key = "Auto-apply downloaded subtitles",
            title = "Auto-apply downloaded subtitles",
            description = "Automatically attach and activate downloaded subtitles into player",
            iconRes = SettingsR.drawable.mochy10_download,
            keywords = "auto apply download attach subtitle",
            checked = prefs.autoApplyDownloadedSubtitles,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoApplyDownloadedSubtitles) },
        ),
        mochySwitchEntry(
            key = "Auto-search subtitles",
            title = "Auto-search subtitles",
            description = "Automatically lookup subtitles for movies and series in multi-provider engines",
            iconRes = SettingsR.drawable.mochy10_search_outline,
            keywords = "auto search online lookup provider movies series",
            checked = prefs.autoSearchOnlineSubtitles,
            onCheckedChange = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoSearchOnlineSubtitles) },
        ),
    ).matchingQuery(query)

    val showTranslationRoute = matchesQuery(
        query,
        "translation route target language engine ai",
        currentTargetLang,
        currentEngine,
    )
    val translationItems = listOf(
        mochyLinkEntry(
            key = "Translation target language",
            title = "Translation Target Language",
            value = currentTargetLang,
            iconRes = SettingsR.drawable.mochy10_translate,
            keywords = "translate language target ai subtitle",
            onClick = {
                onEvent(
                    SubtitlePreferencesUiEvent.ShowDialog(
                        SubtitlePreferenceDialog.SubtitleTranslationLanguageDialog,
                    ),
                )
            },
        ),
        mochyLinkEntry(
            key = "Translation engine",
            title = "Translation Engine",
            value = currentEngine,
            iconRes = SettingsR.drawable.mochy10_discover_tune,
            keywords = "engine google mlkit fast auto translator",
            onClick = {
                onEvent(
                    SubtitlePreferencesUiEvent.ShowDialog(
                        SubtitlePreferenceDialog.SubtitleTranslationEngineDialog,
                    ),
                )
            },
        ),
    ).matchingQuery(query)

    val cacheItems = listOf(
        mochyLinkEntry(
            key = "Clear subtitle cache",
            title = "Clear Subtitle Cache",
            value = "Cached subtitles and translations (${uiState.cacheSizeFormatted})",
            iconRes = SettingsR.drawable.mochy10_delete,
            keywords = "clear cache delete storage subtitles translations",
            danger = true,
            onClick = { onEvent(SubtitlePreferencesUiEvent.ClearSubtitleCache) },
        ),
    ).matchingQuery(query)

    val renderedAppearanceItems = if (query.isBlank()) {
        appearanceItems
    } else {
        appearanceItems.filter { it.isVisible != false }
    }

    val hasAppearanceContent = showPreview || renderedAppearanceItems.isNotEmpty() || showTextSizeSlider
    val hasTranslationContent = showTranslationRoute || translationItems.isNotEmpty()
    val hasAnyContent = playbackItems.isNotEmpty() ||
        hasAppearanceContent ||
        onlineItems.isNotEmpty() ||
        hasTranslationContent ||
        cacheItems.isNotEmpty()

    MochySubSettingsScaffold(
        title = stringResource(id = R.string.subtitle),
        onBack = onNavigateUp,
        searchBar = {
            MochySubSearchBar(
                query = query,
                onQueryChange = { query = it },
                placeholder = "Search subtitle settings...",
            )
        },
    ) {
        if (!hasAnyContent) {
            Text(
                text = "Nothing matches \"$query\"",
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            MochySettingsSection(
                title = stringResource(id = R.string.playback),
                items = playbackItems,
            )

            if (hasAppearanceContent) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .mochyHighlightTarget("subtitle_appearance", cornerRadius = 28.dp),
                ) {
                    Text(
                        text = stringResource(id = R.string.appearance_name),
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        color = Color.White,
                        modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                    )

                    if (showPreview) {
                        SubtitlePreviewCard(
                            prefs = prefs,
                            fontLabel = fontName,
                            onSelectFont = { font ->
                                onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleFont(font))
                            },
                        )
                        if (renderedAppearanceItems.isNotEmpty() || showTextSizeSlider) {
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                    }

                    if (renderedAppearanceItems.isNotEmpty()) {
                        MochySettingsSection(
                            title = null,
                            items = renderedAppearanceItems,
                        )
                    }

                    if (showTextSizeSlider) {
                        val sizeFraction = (prefs.subtitleTextSize - MIN_SUBTITLE_SIZE).toFloat() /
                            (MAX_SUBTITLE_SIZE - MIN_SUBTITLE_SIZE).toFloat()
                        MochyBareSliderCard(
                            title = textSizeTitle,
                            valueText = "${prefs.subtitleTextSize}sp",
                            startLabel = "${MIN_SUBTITLE_SIZE}sp",
                            endLabel = "${MAX_SUBTITLE_SIZE}sp",
                            fraction = sizeFraction,
                            enabled = !prefs.useSystemCaptionStyle,
                            onFractionChange = { f ->
                                val next = (MIN_SUBTITLE_SIZE + f.coerceIn(0f, 1f) * (MAX_SUBTITLE_SIZE - MIN_SUBTITLE_SIZE))
                                    .roundToInt()
                                    .coerceIn(MIN_SUBTITLE_SIZE, MAX_SUBTITLE_SIZE)
                                if (next != prefs.subtitleTextSize) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(next))
                                }
                            },
                        )
                        SliderResetRow(
                            visible = !prefs.useSystemCaptionStyle &&
                                prefs.subtitleTextSize != PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE,
                            label = "Reset to ${PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE}sp",
                            contentDescription = "Reset subtitle text size",
                            onReset = {
                                onEvent(
                                    SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(
                                        PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE,
                                    ),
                                )
                            },
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
            }

            MochySettingsSection(
                title = "Online Subtitles & Download",
                items = onlineItems,
            )

            if (hasTranslationContent) {
                Text(
                    text = "AI Subtitle Translation",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = Color.White,
                    modifier = Modifier.padding(start = 4.dp, bottom = 10.dp),
                )
                if (showTranslationRoute) {
                    TranslationRouteStripCard(
                        targetLanguageLabel = currentTargetLang,
                        engineLabel = currentEngine,
                    )
                    if (translationItems.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                    } else {
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
                if (translationItems.isNotEmpty()) {
                    MochySettingsSection(
                        title = null,
                        items = translationItems,
                    )
                }
            }

            MochySettingsSection(
                title = "Cache & Storage",
                items = cacheItems,
            )
        }
    }

    uiState.showDialog?.let { showDialog ->
        when (showDialog) {
            SubtitlePreferenceDialog.SubtitleLanguageDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.preferred_subtitle_lang),
                    onDismissClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(languages) {
                        RadioTextButton(
                            text = it.first,
                            selected = it.second == prefs.preferredSubtitleLanguage,
                            onClick = {
                                onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleLanguage(it.second))
                                onEvent(SubtitlePreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            SubtitlePreferenceDialog.SubtitleFontDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.subtitle_font),
                    onDismissClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(Font.entries.toTypedArray()) {
                        RadioTextButton(
                            text = it.name(),
                            selected = it == prefs.subtitleFont,
                            onClick = {
                                onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleFont(it))
                                onEvent(SubtitlePreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            SubtitlePreferenceDialog.SubtitleEncodingDialog -> {
                OptionsDialog(
                    text = stringResource(id = R.string.subtitle_text_encoding),
                    onDismissClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(charsetResource) {
                        val currentCharset = it.substringAfterLast("(", "").removeSuffix(")")
                        if (currentCharset.isEmpty() || Charset.isSupported(currentCharset)) {
                            RadioTextButton(
                                text = it,
                                selected = currentCharset == prefs.subtitleTextEncoding,
                                onClick = {
                                    onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleEncoding(currentCharset))
                                    onEvent(SubtitlePreferencesUiEvent.ShowDialog(null))
                                },
                            )
                        }
                    }
                }
            }

            SubtitlePreferenceDialog.SubtitleTranslationLanguageDialog -> {
                OptionsDialog(
                    text = "Translation Target Language",
                    onDismissClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(translationLanguages) {
                        RadioTextButton(
                            text = it.first,
                            selected = it.second == prefs.subtitleTranslationTargetLang,
                            onClick = {
                                onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleTranslationTargetLang(it.second))
                                onEvent(SubtitlePreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }

            SubtitlePreferenceDialog.SubtitleTranslationEngineDialog -> {
                OptionsDialog(
                    text = "Translation Engine",
                    onDismissClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(null)) },
                ) {
                    items(translationEngines) {
                        RadioTextButton(
                            text = it.first,
                            selected = it.second == prefs.subtitleTranslationEngine,
                            onClick = {
                                onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleTranslationEngine(it.second))
                                onEvent(SubtitlePreferencesUiEvent.ShowDialog(null))
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitlePreviewCard(
    prefs: PlayerPreferences,
    fontLabel: String,
    onSelectFont: (Font) -> Unit,
) {
    val mappedFontSize = 10.5f + ((prefs.subtitleTextSize.coerceIn(MIN_SUBTITLE_SIZE, MAX_SUBTITLE_SIZE) - MIN_SUBTITLE_SIZE) / 50f) * 8.5f
    val animatedFontSize by animateFloatAsState(
        targetValue = mappedFontSize,
        animationSpec = tween(durationMillis = 160),
        label = "subtitle_preview_size",
    )
    val backdropColor by animateColorAsState(
        targetValue = if (prefs.subtitleBackground) {
            Color.Black.copy(alpha = 0.80f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 180),
        label = "subtitle_preview_backdrop",
    )
    val backdropBorderColor by animateColorAsState(
        targetValue = if (prefs.subtitleBackground) {
            Color.White.copy(alpha = 0.14f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(durationMillis = 180),
        label = "subtitle_preview_backdrop_border",
    )
    val fontFamily = remember(prefs.subtitleFont) {
        when (prefs.subtitleFont) {
            Font.DEFAULT -> FontFamily.Default
            Font.MONOSPACE -> FontFamily.Monospace
            Font.SANS_SERIF -> FontFamily.SansSerif
            Font.SERIF -> FontFamily.Serif
        }
    }
    val orderedFonts = listOf(Font.DEFAULT, Font.SANS_SERIF, Font.SERIF, Font.MONOSPACE)
    val selectedFontIndex = orderedFonts.indexOf(prefs.subtitleFont).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MochySubColors.LabCard)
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
                    text = "Live subtitle preview",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = MochySubColors.Ink,
                )
                Text(
                    text = if (prefs.useSystemCaptionStyle) {
                        "Following Android system caption style"
                    } else {
                        "$fontLabel · ${prefs.subtitleTextSize}sp · ${if (prefs.subtitleTextBold) "Bold" else "Regular"}"
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 12.sp,
                    color = MochySubColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochySubColors.SubPill)
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    text = when {
                        prefs.useSystemCaptionStyle -> "SYSTEM"
                        prefs.subtitleBackground -> "BACKDROP"
                        else -> "CLEAN"
                    },
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.3.sp,
                    color = Color.White,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 7.5f)
                .clip(RoundedCornerShape(15.dp))
                .background(MochySubColors.FrameFill)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF2B2B2D),
                            Color(0xFF18181A),
                            Color(0xFF0C0C0E),
                        ),
                    ),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (prefs.useSystemCaptionStyle) "SYSTEM CAPTION" else "16:9 PREVIEW",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    color = Color.White.copy(alpha = 0.56f),
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        painter = painterResource(id = SettingsR.drawable.mochy10_lyrics),
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = "${prefs.subtitleTextSize}sp",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.78f),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 4.dp)
                    .alpha(if (prefs.useSystemCaptionStyle) 0.72f else 1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(backdropColor)
                    .border(0.6.dp, backdropBorderColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Every frame deserves crisp subtitles.",
                    style = TextStyle(
                        fontSize = animatedFontSize.sp,
                        fontWeight = if (prefs.subtitleTextBold) FontWeight.Bold else FontWeight.Normal,
                        fontFamily = fontFamily,
                        shadow = if (prefs.subtitleBackground) {
                            null
                        } else {
                            Shadow(
                                color = Color.Black.copy(alpha = 0.90f),
                                offset = Offset(0f, 1.5f),
                                blurRadius = 4f,
                            )
                        },
                    ),
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        MochyCustomiseSegmented(
            options = listOf("Default", "Sans", "Serif", "Mono"),
            selectedIndex = selectedFontIndex,
            enabled = !prefs.useSystemCaptionStyle,
            onSelect = { index ->
                onSelectFont(orderedFonts[index])
            },
        )
    }
}

@Composable
private fun TranslationRouteStripCard(
    targetLanguageLabel: String,
    engineLabel: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MochySubColors.LabCard)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MochySubColors.IconCircle),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(id = SettingsR.drawable.mochy10_translate),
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
                text = "Source Track → $targetLanguageLabel",
                fontFamily = JioHotstarFontFamily,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MochySubColors.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = engineLabel,
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = MochySubColors.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SliderResetRow(
    visible: Boolean,
    label: String,
    contentDescription: String,
    onReset: () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically(tween(200)) + fadeIn(tween(200)),
        exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, end = 4.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MochySubColors.SubPill)
                    .clickable(onClick = onReset)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    painter = painterResource(id = SettingsR.drawable.mochy10_refresh),
                    contentDescription = contentDescription,
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = label,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = 0.85f),
                )
            }
        }
    }
}

private fun openSystemCaptionSettings(context: Context) {
    val intents = listOf(
        Intent(Settings.ACTION_CAPTIONING_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    var opened = false
    for (intent in intents) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            opened = true
            break
        } catch (_: ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    if (!opened) {
        Toast.makeText(
            context,
            "Unable to open caption settings on this device.",
            Toast.LENGTH_SHORT,
        ).show()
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
private fun SubtitlePreferencesScreenPreview() {
    KryptonPlayerTheme {
        SubtitlePreferencesContent(
            uiState = SubtitlePreferencesUiState(),
            onEvent = {},
            onNavigateUp = {},
        )
    }
}
