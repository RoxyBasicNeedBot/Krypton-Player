package dev.roxy.kryptonplayer

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.update.ApkAsset
import dev.roxy.kryptonplayer.core.data.update.AppUpdateInfo
import dev.roxy.kryptonplayer.core.data.update.AppUpdateManager
import dev.roxy.kryptonplayer.core.data.update.GitHubCommitInfo
import dev.roxy.kryptonplayer.core.data.update.GitHubReleaseHighlights
import dev.roxy.kryptonplayer.core.data.update.UpdateState
import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.components.WhatsNewScreenState
import dev.roxy.kryptonplayer.core.ui.components.toScreenState
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: PreferencesRepository,
    private val appUpdateManager: AppUpdateManager,
) : ViewModel() {

    private val onboardingPrefs: SharedPreferences =
        context.getSharedPreferences(ONBOARDING_PREFS_NAME, Context.MODE_PRIVATE)

    private val _isOnboardingCompleted = MutableStateFlow(
        onboardingPrefs.getBoolean(KEY_ONBOARDING_COMPLETED, false),
    )
    val isOnboardingCompleted: StateFlow<Boolean> = _isOnboardingCompleted.asStateFlow()

    private val onboardingPrefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == KEY_ONBOARDING_COMPLETED) {
            val completed = prefs.getBoolean(KEY_ONBOARDING_COMPLETED, false)
            _isOnboardingCompleted.value = completed
            if (completed) {
                maybeLoadPostUpdateWhatsNew()
            }
        }
    }

    private val _whatsNewState = MutableStateFlow<WhatsNewScreenState?>(null)
    val whatsNewState: StateFlow<WhatsNewScreenState?> = _whatsNewState.asStateFlow()

    private var whatsNewCheckedThisSession = false

    val updateState: StateFlow<UpdateState> = appUpdateManager.updateState
    val gitHubCommits: StateFlow<List<GitHubCommitInfo>> = appUpdateManager.gitHubCommits

    init {
        onboardingPrefs.registerOnSharedPreferenceChangeListener(onboardingPrefsListener)
        if (_isOnboardingCompleted.value) {
            maybeLoadPostUpdateWhatsNew()
        }

        viewModelScope.launch {
            preferencesRepository.playerPreferences.collect { prefs ->
                if (prefs.onboardingCompleted && !_isOnboardingCompleted.value) {
                    onboardingPrefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, true).apply()
                    _isOnboardingCompleted.value = true
                    maybeLoadPostUpdateWhatsNew()
                }
            }
        }

        viewModelScope.launch {
            delay(1500) // gentle initial delay for smooth app launch
            checkForUpdatesNow()
        }
    }

    private suspend fun checkForUpdatesNow() {
        try {
            appUpdateManager.checkForUpdates(manual = false)
        } catch (_: Exception) {}
    }

    fun checkForUpdatesOnForeground() {
        viewModelScope.launch {
            checkForUpdatesNow()
        }
    }

    override fun onCleared() {
        onboardingPrefs.unregisterOnSharedPreferenceChangeListener(onboardingPrefsListener)
        super.onCleared()
    }

    val uiState = combine(
        preferencesRepository.applicationPreferences,
        preferencesRepository.playerPreferences
    ) { appPrefs, playerPrefs ->
        MainActivityUiState.Success(
            preferences = appPrefs,
            playerPreferences = playerPrefs
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MainActivityUiState.Success(
            preferences = preferencesRepository.applicationPreferences.value,
            playerPreferences = preferencesRepository.playerPreferences.value
        ),
    )

    fun completeOnboarding() {
        // Mark seen before toggling prefs so the listener never treats fresh setup as an app update.
        whatsNewCheckedThisSession = true
        appUpdateManager.markCurrentVersionWhatsNewSeen()
        _whatsNewState.value = null
        onboardingPrefs.edit().putBoolean(KEY_ONBOARDING_COMPLETED, true).apply()
        _isOnboardingCompleted.value = true
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(onboardingCompleted = true)
            }
        }
    }

    private fun maybeLoadPostUpdateWhatsNew() {
        if (whatsNewCheckedThisSession) return
        if (!_isOnboardingCompleted.value) return
        if (!appUpdateManager.shouldShowPostUpdateWhatsNew(onboardingCompleted = true)) {
            whatsNewCheckedThisSession = true
            return
        }
        whatsNewCheckedThisSession = true

        val (currentCode, currentName) = appUpdateManager.getInstalledVersionInfo()
        val initialFallback = GitHubReleaseHighlights.buildFallbackPayload(
            versionName = currentName,
            versionCode = currentCode,
        )
        _whatsNewState.value = initialFallback.toScreenState(isLoading = true)

        viewModelScope.launch {
            val resolved = runCatching {
                appUpdateManager.resolveInstalledWhatsNew(forceRefresh = false)
            }.getOrDefault(initialFallback)
            if (_whatsNewState.value != null) {
                _whatsNewState.value = resolved.toScreenState(isLoading = false)
            }
        }
    }

    fun markPostUpdateWhatsNewShown() {
        appUpdateManager.markCurrentVersionWhatsNewSeen()
    }

    fun dismissPostUpdateWhatsNew() {
        appUpdateManager.markCurrentVersionWhatsNewSeen()
        _whatsNewState.value = null
    }

    fun setGestureControlsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(
                    enableVolumeSwipeGesture = enabled,
                    enableBrightnessSwipeGesture = enabled,
                    useLongPressControls = enabled,
                )
            }
        }
    }

    fun setLyricsBlurEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(lyricsLineBlur = enabled)
            }
        }
    }

    fun setAutoPipEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.updatePlayerPreferences {
                it.copy(autoPip = enabled)
            }
        }
    }

    fun checkForUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            if (manual) {
                appUpdateManager.clearUpdatePromptSnooze()
            }
            appUpdateManager.checkForUpdates(manual = manual)
        }
    }

    fun snoozeUpdatePrompt(tag: String = "") {
        appUpdateManager.snoozeUpdatePrompt(tag)
    }

    fun isUpdatePromptSnoozed(tag: String = ""): Boolean {
        return appUpdateManager.isUpdatePromptSnoozed(tag)
    }

    fun skipVersion(tag: String) {
        appUpdateManager.skipVersion(tag)
    }

    fun cancelDownload() {
        appUpdateManager.cancelDownload()
    }

    fun downloadAndInstall(info: AppUpdateInfo, asset: ApkAsset? = null) {
        appUpdateManager.downloadAndInstall(info, asset)
    }

    fun installApk(uri: Uri? = null) {
        appUpdateManager.installApk(uri)
    }

    fun resumePendingInstall(): Boolean {
        return appUpdateManager.resumePendingInstall()
    }

    fun resetUpdateState() {
        appUpdateManager.resetState()
    }

    companion object {
        const val ONBOARDING_PREFS_NAME = "krypton_onboarding_prefs"
        const val KEY_ONBOARDING_COMPLETED = "onboarding_completed"
    }
}

sealed interface MainActivityUiState {
    data object Loading : MainActivityUiState
    data class Success(
        val preferences: ApplicationPreferences,
        val playerPreferences: PlayerPreferences,
    ) : MainActivityUiState
}
