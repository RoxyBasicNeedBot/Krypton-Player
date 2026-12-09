package dev.roxy.kryptonplayer.settings.screens.subtitle

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.roxy.kryptonplayer.core.model.Font
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.ClickablePreferenceItem
import dev.roxy.kryptonplayer.core.ui.components.MochiSectionLabel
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

    Scaffold(
        topBar = {
            MochiSubScreenTopBar(
                title = stringResource(id = R.string.subtitle),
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
                MochiSectionLabel(text = stringResource(id = R.string.playback))
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.preferred_subtitle_lang),
                        description = LocalesHelper.getLocaleDisplayLanguage(uiState.preferences.preferredSubtitleLanguage)
                            .takeIf { it.isNotBlank() } ?: stringResource(R.string.preferred_subtitle_lang_description),
                        icon = NextIcons.Language,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleLanguageDialog)) },
                        isFirstItem = true,
                    )
                    ClickablePreferenceItem(
                        title = stringResource(R.string.subtitle_text_encoding),
                        description = charsetResource.first { it.contains(uiState.preferences.subtitleTextEncoding) },
                        icon = NextIcons.Subtitle,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleEncodingDialog)) },
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = stringResource(id = R.string.appearance_name))
                Column(
                    modifier = Modifier.mochyHighlightTarget("subtitle_appearance", cornerRadius = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    PreferenceSwitchWithDivider(
                        title = stringResource(R.string.system_caption_style),
                        description = stringResource(R.string.system_caption_style_desc),
                        icon = NextIcons.Caption,
                        isChecked = uiState.preferences.useSystemCaptionStyle,
                        onChecked = { onEvent(SubtitlePreferencesUiEvent.ToggleUseSystemCaptionStyle) },
                        onClick = { context.startActivity(Intent(Settings.ACTION_CAPTIONING_SETTINGS)) },
                        isFirstItem = true,
                    )
                    ClickablePreferenceItem(
                        title = stringResource(id = R.string.subtitle_font),
                        description = uiState.preferences.subtitleFont.name(),
                        icon = NextIcons.Font,
                        enabled = uiState.preferences.useSystemCaptionStyle.not(),
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ShowDialog(SubtitlePreferenceDialog.SubtitleFontDialog)) },
                    )
                    PreferenceSwitch(
                        title = stringResource(id = R.string.subtitle_text_bold),
                        description = stringResource(id = R.string.subtitle_text_bold_desc),
                        icon = NextIcons.Bold,
                        enabled = uiState.preferences.useSystemCaptionStyle.not(),
                        isChecked = uiState.preferences.subtitleTextBold,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleTextBold) },
                    )
                    PreferenceSlider(
                        title = stringResource(id = R.string.subtitle_text_size),
                        description = uiState.preferences.subtitleTextSize.toString(),
                        icon = NextIcons.FontSize,
                        enabled = uiState.preferences.useSystemCaptionStyle.not(),
                        value = uiState.preferences.subtitleTextSize.toFloat(),
                        valueRange = 10f..60f,
                        onValueChange = { onEvent(SubtitlePreferencesUiEvent.UpdateSubtitleFontSize(it.toInt())) },
                        trailingContent = {
                            FilledIconButton(
                                enabled = uiState.preferences.useSystemCaptionStyle.not(),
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
                        enabled = uiState.preferences.useSystemCaptionStyle.not(),
                        isChecked = uiState.preferences.subtitleBackground,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleSubtitleBackground) },
                    )
                    PreferenceSwitch(
                        title = stringResource(R.string.embedded_styles),
                        description = stringResource(R.string.embedded_styles_desc),
                        icon = NextIcons.Style,
                        isChecked = uiState.preferences.applyEmbeddedStyles,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleApplyEmbeddedStyles) },
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = "Online Subtitles & Download")
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    PreferenceSwitch(
                        title = "Auto-apply downloaded subtitles",
                        description = "Automatically attach and activate downloaded subtitles into player",
                        icon = NextIcons.DownloadVector,
                        isChecked = uiState.preferences.autoApplyDownloadedSubtitles,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoApplyDownloadedSubtitles) },
                        isFirstItem = true,
                    )
                    PreferenceSwitch(
                        title = "Auto-search subtitles",
                        description = "Automatically lookup subtitles for movies and series in multi-provider engines",
                        icon = NextIcons.Search,
                        isChecked = uiState.preferences.autoSearchOnlineSubtitles,
                        onClick = { onEvent(SubtitlePreferencesUiEvent.ToggleAutoSearchOnlineSubtitles) },
                        isLastItem = true,
                    )
                }

                MochiSectionLabel(text = "AI Subtitle Translation")
                Column(
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    val currentTargetLang = translationLanguages.firstOrNull {
                        it.second == uiState.preferences.subtitleTranslationTargetLang
                    }?.first ?: uiState.preferences.subtitleTranslationTargetLang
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
                    val currentEngine = translationEngines.firstOrNull {
                        it.second == uiState.preferences.subtitleTranslationEngine
                    }?.first ?: "Auto High-Speed"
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
                            selected = it.second == uiState.preferences.preferredSubtitleLanguage,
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
                            selected = it == uiState.preferences.subtitleFont,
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
                                selected = currentCharset == uiState.preferences.subtitleTextEncoding,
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
                            selected = it.second == uiState.preferences.subtitleTranslationTargetLang,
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
                            selected = it.second == uiState.preferences.subtitleTranslationEngine,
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
