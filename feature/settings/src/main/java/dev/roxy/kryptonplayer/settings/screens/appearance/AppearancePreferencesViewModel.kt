package dev.roxy.kryptonplayer.settings.screens.appearance

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.ThemeConfig
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class AppearancePreferencesViewModel @Inject constructor(
    private val preferencesRepository: PreferencesRepository,
) : ViewModel() {

    private val uiStateInternal = MutableStateFlow(
        AppearancePreferencesUiState(
            preferences = preferencesRepository.applicationPreferences.value,
        ),
    )
    val uiState = uiStateInternal.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.applicationPreferences.collect { preferences ->
                uiStateInternal.update { it.copy(preferences = preferences) }
            }
        }
    }

    fun onEvent(event: AppearancePreferencesEvent) {
        when (event) {
            is AppearancePreferencesEvent.ShowDialog -> showDialog(event.value)
            AppearancePreferencesEvent.ToggleDarkTheme -> toggleDarkTheme()
            is AppearancePreferencesEvent.UpdateThemeConfig -> updateThemeConfig(event.themeConfig)
            AppearancePreferencesEvent.ToggleUseDynamicColors -> toggleUseDynamicColors()
            AppearancePreferencesEvent.ToggleUseHighContrastDarkTheme -> toggleUseHighContrastDarkTheme()
            is AppearancePreferencesEvent.UpdatePlayerSliderStyle -> updatePlayerSliderStyle(event.style)
            AppearancePreferencesEvent.TogglePureBlack -> togglePureBlack()
            AppearancePreferencesEvent.ToggleEnableMeshBackground -> toggleEnableMeshBackground()
            is AppearancePreferencesEvent.UpdateNavigationBarStyle -> updateNavigationBarStyle(event.style)
            AppearancePreferencesEvent.ToggleDisableBlur -> toggleDisableBlur()
            is AppearancePreferencesEvent.UpdateBlurRadius -> updateBlurRadius(event.radius)
            AppearancePreferencesEvent.ToggleUseSystemFont -> toggleUseSystemFont()
        }
    }

    private fun showDialog(value: AppearancePreferenceDialog?) {
        uiStateInternal.update {
            it.copy(showDialog = value)
        }
    }

    private fun updatePreferences(transform: (ApplicationPreferences) -> ApplicationPreferences) {
        viewModelScope.launch {
            preferencesRepository.updateApplicationPreferences(transform)
        }
    }

    private fun toggleDarkTheme() {
        // Krypton Player is locked permanently to Dark Mode
        updatePreferences { it.copy(themeConfig = ThemeConfig.ON) }
    }

    private fun updateThemeConfig(themeConfig: ThemeConfig) {
        // Krypton Player is locked permanently to Dark Mode
        updatePreferences { it.copy(themeConfig = ThemeConfig.ON) }
    }

    private fun toggleUseDynamicColors() {
        updatePreferences { it.copy(useDynamicColors = !it.useDynamicColors) }
    }

    private fun toggleUseHighContrastDarkTheme() {
        updatePreferences { it.copy(useHighContrastDarkTheme = !it.useHighContrastDarkTheme) }
    }

    private fun togglePureBlack() {
        updatePreferences { it.copy(pureBlack = !it.pureBlack) }
    }

    private fun toggleEnableMeshBackground() {
        updatePreferences { it.copy(enableMeshBackground = !it.enableMeshBackground) }
    }

    private fun updatePlayerSliderStyle(style: String) {
        updatePreferences { it.copy(playerSliderStyle = style) }
    }

    private fun updateNavigationBarStyle(style: String) {
        updatePreferences { it.copy(navigationBarStyle = style) }
    }

    private fun toggleDisableBlur() {
        updatePreferences { it.copy(disableBlur = !it.disableBlur) }
    }

    private fun updateBlurRadius(radius: Float) {
        val clampedRadius = radius.coerceIn(0f, 64f)
        updatePreferences { it.copy(blurRadius = clampedRadius) }
    }

    private fun toggleUseSystemFont() {
        updatePreferences { it.copy(useSystemFont = !it.useSystemFont) }
    }
}

@Stable
data class AppearancePreferencesUiState(
    val showDialog: AppearancePreferenceDialog? = null,
    val preferences: ApplicationPreferences = ApplicationPreferences(),
)

sealed interface AppearancePreferencesEvent {
    data class ShowDialog(val value: AppearancePreferenceDialog?) : AppearancePreferencesEvent
    data object ToggleDarkTheme : AppearancePreferencesEvent
    data class UpdateThemeConfig(val themeConfig: ThemeConfig) : AppearancePreferencesEvent
    data object ToggleUseDynamicColors : AppearancePreferencesEvent
    data object ToggleUseHighContrastDarkTheme : AppearancePreferencesEvent
    data class UpdatePlayerSliderStyle(val style: String) : AppearancePreferencesEvent
    data object TogglePureBlack : AppearancePreferencesEvent
    data object ToggleEnableMeshBackground : AppearancePreferencesEvent
    data class UpdateNavigationBarStyle(val style: String) : AppearancePreferencesEvent
    data object ToggleDisableBlur : AppearancePreferencesEvent
    data class UpdateBlurRadius(val radius: Float) : AppearancePreferencesEvent
    data object ToggleUseSystemFont : AppearancePreferencesEvent
}

sealed interface AppearancePreferenceDialog {
    data object Theme : AppearancePreferenceDialog
    data object SliderStyle : AppearancePreferenceDialog
    data object NavigationBarStyle : AppearancePreferenceDialog
}
