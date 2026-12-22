package dev.roxy.kryptonplayer.settings.screens.subtitle

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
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
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiCategoryHeroCard
import dev.roxy.kryptonplayer.core.ui.components.MochiPreviewFrame
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsCard
import dev.roxy.kryptonplayer.core.ui.components.MochiSettingsColors
import dev.roxy.kryptonplayer.core.ui.components.MochiSubScreenTopBar
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSlider
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSwitch
import dev.roxy.kryptonplayer.core.ui.components.PreferenceSwitchWithDivider
import dev.roxy.kryptonplayer.core.ui.components.RadioTextButton
import dev.roxy.kryptonplayer.core.ui.components.mochyHighlightTarget
import dev.roxy.kryptonplayer.core.ui.designsystem.NextIcons
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import dev.roxy.kryptonplayer.settings.composables.OptionsDialog
import dev.roxy.kryptonplayer.settings.extensions.name
import dev.roxy.kryptonplayer.settings.utils.LocalesHelper
import java.nio.charset.Charset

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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

    val resetIconButtonColors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MochiSettingsColors.Row,
        contentColor = MochiSettingsColors.TextPrimary,
        disabledContainerColor = MochiSettingsColors.Stage,
        disabledContentColor = MochiSettingsColors.TextMuted,
    )

    val fontName = prefs.subtitleFont.name()
    val heroBadges = remember(prefs.subtitleTextSize, fontName) {
        listOf("${prefs.subtitleTextSize}sp", fontName)
    }

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.subtitle),
                subtitle = "Typography, online search & AI translate",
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
                    lottieRes = R.raw.mochy_anim_subtitle_cards,
                    title = "Subtitles & AI Translate",
                    subtitle = "Live typography, styling & multi-engine translation",
                    badges = heroBadges,
                    lottieSize = 44.dp,
                    lottieSpeed = 0.7f,
                )

                MochiSectionLabel(text = stringResource(id = R.string.playback))
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.preferred_subtitle_lang),
                        description = LocalesHelper.getLocaleDisplayLanguage(prefs.preferredSubtitleLanguage)
                            .takeIf { it.isNotBlank() } ?: stringResource(R.string.preferred_subtitle_lang_description),
                        icon = NextIcons.Language,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleLanguageDialog)) },
                        isFirstItem = true,
                    )
                    ClickablePreferenceItem(
                        title = stringResource(R.string.subtitle_text_encoding),
                        description = charsetResource.first { it.contains(prefs.subtitleTextEncoding) },
                        icon = NextIcons.Subtitle,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleEncodingDialog)) },
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = stringResource(id = R.string.appearance_name))
                Column(
                    modifier = Modifier.mochyHighlightTarget("subtitle_appearance", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SubtitleCinemaPreviewCard(
                        prefs = prefs,
                        fontLabel = fontName,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        PreferenceSwitchWithDivider(
                            title = stringResource(R.string.system_caption_style),
                            description = stringResource(R.string.system_caption_style_desc),
                            icon = NextIcons.Caption,
                            isChecked = prefs.useSystemCaptionStyle,
                            onChecked = { onEvent(SubtitlePreferencesUiEvent.ToggleUseSystemCaptionStyle) },
                            onClick = {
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
                            },
                            isFirstItem = true,
                        )
                        ClickablePreferenceItem(
                            title = stringResource(id = R.string.subtitle_font),
                            description = fontName,
                            icon = NextIcons.Font,
                            enabled = prefs.useSystemCaptionStyle.not(),
                            onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleFontDialog)) },
                        )
                        PreferenceSwitch(
                            title = stringResource(id = R.string.subtitle_text_bold),
                            description = stringResource(id = R.string.subtitle_text_bold_desc),
                            icon = NextIcons.Bold,
                            enabled = prefs.useSystemCaptionStyle.not(),
                            isChecked = prefs.subtitleTextBold,
                            onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleTextBold) },
                        )
                        PreferenceSlider(
                            title = stringResource(id = R.string.subtitle_text_size),
                            description = "${prefs.subtitleTextSize}sp",
                            icon = NextIcons.FontSize,
                            enabled = prefs.useSystemCaptionStyle.not(),
                            value = prefs.subtitleTextSize.toFloat(),
                            valueRange = 10f..60f,
                            onValueChange = { onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(it.toInt())) },
                            trailingContent = {
                                FilledIconButton(
                                    enabled = prefs.useSystemCaptionStyle.not(),
                                    onClick = {
                                        onEvent(
                                            SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(
                                                PlayerPreferences.DEFAULT_SUBTITLE_TEXT_SIZE,
                                            ),
                                        )
                                    },
                                    colors = resetIconButtonColors,
                                ) {
                                    Icon(
                                        imageVector = NextIcons.History,
                                        contentDescription = stringResource(id = R.string.reset_seek_increment),
                                    )
                                }
                            },
                        )
                        PreferenceSwitch(
                            title = stringResource(id = R.string.subtitle_background),
                            description = stringResource(id = R.string.subtitle_background_desc),
                            icon = NextIcons.Background,
                            enabled = prefs.useSystemCaptionStyle.not(),
                            isChecked = prefs.subtitleBackground,
                            onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleBackground) },
                        )
                        PreferenceSwitch(
                            title = stringResource(R.string.embedded_styles),
                            description = stringResource(R.string.embedded_styles_desc),
                            icon = NextIcons.Style,
                            isChecked = prefs.applyEmbeddedStyles,
                            onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleApplyEmbeddedStyles) },
                            isLastItem = true,
                        )
                    }
                }

                MochiSectionLabel(text = "Online Subtitles & Download")
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    PreferenceSwitch(
                        title = "Auto-apply downloaded subtitles",
                        description = "Automatically attach and activate downloaded subtitles into player",
                        icon = NextIcons.DownloadVector,
                        isChecked = prefs.autoApplyDownloadedSubtitles,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoApplyDownloadedSubtitles) },
                        isFirstItem = true,
                    )
                    PreferenceSwitch(
                        title = "Auto-search subtitles",
                        description = "Automatically lookup subtitles for movies and series in multi-provider engines",
                        icon = NextIcons.Search,
                        isChecked = prefs.autoSearchOnlineSubtitles,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoSearchOnlineSubtitles) },
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = "AI Subtitle Translation")
                val currentTargetLang = translationLanguages.firstOrNull {
                    it.second == prefs.subtitleTranslationTargetLang
                }?.first ?: prefs.subtitleTranslationTargetLang
                val currentEngine = translationEngines.firstOrNull {
                    it.second == prefs.subtitleTranslationEngine
                }?.first ?: "Auto High-Speed"

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TranslationRouteStripCard(
                        targetLanguageLabel = currentTargetLang,
                        engineLabel = currentEngine,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                    ) {
                        ClickablePreferenceItem(
                            title = "Translation Target Language",
                            description = currentTargetLang,
                            icon = NextIcons.Translate,
                            onClick = {
                                onEvent(
                                    SubtitlePreferencesUiEvent.ShowDialog(
                                        SubtitlePreferenceDialog.SubtitleTranslationLanguageDialog,
                                    ),
                                )
                            },
                            isFirstItem = true,
                        )
                        ClickablePreferenceItem(
                            title = "Translation Engine",
                            description = currentEngine,
                            icon = NextIcons.Settings,
                            onClick = {
                                onEvent(
                                    SubtitlePreferencesUiEvent.ShowDialog(
                                        SubtitlePreferenceDialog.SubtitleTranslationEngineDialog,
                                    ),
                                )
                            },
                            isLastItem = true,
                        )
                    }
                }

                MochiSectionLabel(text = "Cache & Storage")
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = "Clear Subtitle Cache",
                        description = "Freed cached subtitles and translations (${uiState.cacheSizeFormatted})",
                        icon = NextIcons.Delete,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ClearSubtitleCache) },
                        isFirstItem = true,
                        isLastItem = true,
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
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

/**
 * Live 16:7.5 widescreen subtitle cinema preview responding immediately to font family,
 * bold toggle, font scale slider, and obsidian caption backdrop setting.
 */
@Composable
private fun SubtitleCinemaPreviewCard(
    prefs: PlayerPreferences,
    fontLabel: String,
) {
    val mappedFontSize = 10.5f + ((prefs.subtitleTextSize.coerceIn(10, 60) - 10) / 50f) * 8.5f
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

    MochiSettingsCard {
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
                        text = "Live Subtitle Cinema",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                    Text(
                        text = if (prefs.useSystemCaptionStyle) {
                            "Following Android system caption style"
                        } else {
                            "$fontLabel · ${prefs.subtitleTextSize}sp · ${if (prefs.subtitleTextBold) "Bold" else "Regular"}"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = MochiSettingsColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MochiSettingsColors.Row,
                    border = BorderStroke(0.6.dp, MochiSettingsColors.BorderSubtle),
                ) {
                    Text(
                        text = when {
                            prefs.useSystemCaptionStyle -> "SYSTEM"
                            prefs.subtitleBackground -> "BACKDROP"
                            else -> "CLEAN"
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.3.sp,
                        ),
                        color = MochiSettingsColors.TextPrimary,
                    )
                }
            }

            MochiPreviewFrame(
                aspectRatio = 16f / 7.5f,
                showBottomFade = false,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color(0xFF0E1016),
                                    Color(0xFF090A0D),
                                    Color(0xFF050608),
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
                            text = if (prefs.useSystemCaptionStyle) "SYSTEM CAPTION" else "16:9 CINEMA STAGE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.4.sp,
                            ),
                            color = MochiSettingsColors.TextMuted,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.mochy_ic_linear_scale),
                                contentDescription = null,
                                tint = MochiSettingsColors.TextSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "${prefs.subtitleTextSize}sp",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = MochiSettingsColors.TextSecondary,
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
                            style = MaterialTheme.typography.bodyMedium.copy(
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
            }
        }
    }
}

/**
 * Compact obsidian summary strip highlighting the active AI translation language and engine.
 */
@Composable
private fun TranslationRouteStripCard(
    targetLanguageLabel: String,
    engineLabel: String,
) {
    MochiSettingsCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MochiSettingsColors.IconBadge),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.mochy_ic_translate),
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
                    text = "Source Track -> $targetLanguageLabel",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MochiSettingsColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = engineLabel,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = MochiSettingsColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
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
