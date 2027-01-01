package dev.roxy.kryptonplayer.settings.screens.lyrics

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsRepository
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsTranslator
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.model.LyricsConfig
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class LyricsPreferencesViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
    private val lyricsRepository: LyricsRepository,
    private val lyricsTranslator: LyricsTranslator,
) : ViewModel() {

    private val uiStateInternal = MutableStateFlow(
        LyricsPreferencesUiState(
            preferences = preferencesRepository.playerPreferences.value,
            cacheCount = lyricsRepository.cacheCount,
        ),
    )
    val uiState = uiStateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { preferences ->
                uiStateInternal.update { it.copy(preferences = preferences) }
            }
        }
    }

    fun onEvent(event: LyricsPreferencesUiEvent) {
        when (event) {
            is LyricsPreferencesUiEvent.ShowDialog -> showDialog(event.dialog)
            is LyricsPreferencesUiEvent.UpdateLyricsMode -> update { it.copy(lyricsMode = event.mode) }
            is LyricsPreferencesUiEvent.UpdateLyricsTextSize -> update { it.copy(lyricsTextSize = event.size) }
            is LyricsPreferencesUiEvent.UpdateLyricsLineSpacing -> update { it.copy(lyricsLineSpacing = event.spacing) }
            is LyricsPreferencesUiEvent.UpdateLyricsProvider -> update { it.copy(lyricsProvider = event.providerId) }
            is LyricsPreferencesUiEvent.UpdateLyricsSecondaryMode -> update {
                it.copy(
                    lyricsSecondaryMode = event.modeId,
                    lyricsRomanize = event.modeId == "ROMANIZE" || event.modeId == "BOTH",
                )
            }
            is LyricsPreferencesUiEvent.UpdateLyricsTranslationLang -> update { it.copy(lyricsTranslationTargetLang = event.langCode) }
            is LyricsPreferencesUiEvent.UpdateLyricsInlinePosition -> update { it.copy(lyricsInlinePosition = event.posId) }
            is LyricsPreferencesUiEvent.UpdateLyricsInlineLineCount -> update {
                it.copy(lyricsInlineLineCount = event.count.coerceIn(LyricsConfig.MIN_INLINE_LINES, LyricsConfig.MAX_INLINE_LINES))
            }
            is LyricsPreferencesUiEvent.UpdateLyricsSyncOffset -> update {
                it.copy(lyricsSyncOffset = event.offsetMs.coerceIn(LyricsConfig.MIN_OFFSET_MS, LyricsConfig.MAX_OFFSET_MS))
            }
            LyricsPreferencesUiEvent.ToggleLyricsEnabled -> update { it.copy(lyricsEnabled = !it.lyricsEnabled) }
            LyricsPreferencesUiEvent.ToggleLyricsLineBlur -> update { it.copy(lyricsLineBlur = !it.lyricsLineBlur) }
            LyricsPreferencesUiEvent.ToggleLyricsAutoScroll -> update { it.copy(lyricsAutoScroll = !it.lyricsAutoScroll) }
            LyricsPreferencesUiEvent.ToggleLyricsClickToSeek -> update { it.copy(lyricsClickToSeek = !it.lyricsClickToSeek) }
            LyricsPreferencesUiEvent.ToggleLyricsRomanize -> update { it.copy(lyricsRomanize = !it.lyricsRomanize) }
            LyricsPreferencesUiEvent.ToggleLyricsRomanizeAsMain -> update { it.copy(lyricsRomanizeAsMain = !it.lyricsRomanizeAsMain) }
            LyricsPreferencesUiEvent.ToggleBetterLyrics -> update { it.copy(enableBetterLyrics = !it.enableBetterLyrics) }
            LyricsPreferencesUiEvent.ToggleUnison -> update { it.copy(enableUnison = !it.enableUnison) }
            LyricsPreferencesUiEvent.ToggleYouLyPlus -> update { it.copy(enableYouLyPlus = !it.enableYouLyPlus) }
            LyricsPreferencesUiEvent.ToggleLrcRed -> update { it.copy(enableLrcRed = !it.enableLrcRed) }
            LyricsPreferencesUiEvent.ToggleLrcLib -> update { it.copy(enableLrcLib = !it.enableLrcLib) }
            LyricsPreferencesUiEvent.ToggleDeezer -> update { it.copy(enableDeezer = !it.enableDeezer) }
            LyricsPreferencesUiEvent.ToggleNetEase -> update { it.copy(enableNetEase = !it.enableNetEase) }
            LyricsPreferencesUiEvent.ToggleQQMusic -> update { it.copy(enableQQMusic = !it.enableQQMusic) }
            LyricsPreferencesUiEvent.ToggleKuGou -> update { it.copy(enableKugou = !it.enableKugou) }
            LyricsPreferencesUiEvent.ToggleLyricsOvh -> update { it.copy(enableLyricsOvh = !it.enableLyricsOvh) }
            LyricsPreferencesUiEvent.TogglePaxsenix -> update { it.copy(enablePaxsenix = !it.enablePaxsenix) }
            LyricsPreferencesUiEvent.ClearLyricsCache -> clearLyricsCache()
        }
    }

    private fun update(transform: (PlayerPreferences) -> PlayerPreferences) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences(transform)
        }
    }

    private fun showDialog(dialog: LyricsPreferenceDialog?) {
        uiStateInternal.update { it.copy(showDialog = dialog) }
    }

    private fun clearLyricsCache() {
        lyricsRepository.clearCache()
        lyricsTranslator.clearCache()
        uiStateInternal.update { it.copy(cacheCount = 0) }
    }
}

@Stable
data class LyricsPreferencesUiState(
    val preferences: PlayerPreferences = PlayerPreferences(),
    val showDialog: LyricsPreferenceDialog? = null,
    val cacheCount: Int = 0,
)

sealed interface LyricsPreferencesUiEvent {
    data class ShowDialog(val dialog: LyricsPreferenceDialog?) : LyricsPreferencesUiEvent
    data class UpdateLyricsMode(val mode: String) : LyricsPreferencesUiEvent
    data class UpdateLyricsTextSize(val size: Int) : LyricsPreferencesUiEvent
    data class UpdateLyricsLineSpacing(val spacing: Float) : LyricsPreferencesUiEvent
    data class UpdateLyricsProvider(val providerId: String) : LyricsPreferencesUiEvent
    data class UpdateLyricsSecondaryMode(val modeId: String) : LyricsPreferencesUiEvent
    data class UpdateLyricsTranslationLang(val langCode: String) : LyricsPreferencesUiEvent
    data class UpdateLyricsInlinePosition(val posId: String) : LyricsPreferencesUiEvent
    data class UpdateLyricsInlineLineCount(val count: Int) : LyricsPreferencesUiEvent
    data class UpdateLyricsSyncOffset(val offsetMs: Int) : LyricsPreferencesUiEvent
    data object ToggleLyricsEnabled : LyricsPreferencesUiEvent
    data object ToggleLyricsLineBlur : LyricsPreferencesUiEvent
    data object ToggleLyricsAutoScroll : LyricsPreferencesUiEvent
    data object ToggleLyricsClickToSeek : LyricsPreferencesUiEvent
    data object ToggleLyricsRomanize : LyricsPreferencesUiEvent
    data object ToggleLyricsRomanizeAsMain : LyricsPreferencesUiEvent
    data object ToggleBetterLyrics : LyricsPreferencesUiEvent
    data object ToggleUnison : LyricsPreferencesUiEvent
    data object ToggleYouLyPlus : LyricsPreferencesUiEvent
    data object ToggleLrcRed : LyricsPreferencesUiEvent
    data object ToggleLrcLib : LyricsPreferencesUiEvent
    data object ToggleDeezer : LyricsPreferencesUiEvent
    data object ToggleNetEase : LyricsPreferencesUiEvent
    data object ToggleQQMusic : LyricsPreferencesUiEvent
    data object ToggleKuGou : LyricsPreferencesUiEvent
    data object ToggleLyricsOvh : LyricsPreferencesUiEvent
    data object TogglePaxsenix : LyricsPreferencesUiEvent
    data object ClearLyricsCache : LyricsPreferencesUiEvent
}

enum class LyricsPreferenceDialog {
    MODE,
    PROVIDER,
    SECONDARY_MODE,
    TRANSLATION_LANG,
    INLINE_POSITION,
    INLINE_LINES,
    TEXT_SIZE,
    LINE_SPACING,
    CLEAR_CACHE,
}
