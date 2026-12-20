package dev.roxy.kryptonplayer.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MainTargetTab {
    HOME,
    SEARCH,
    EXPLORE,
}

object MediaPickerTabController {
    val targetTab = MutableStateFlow<MainTargetTab?>(null)
    val pendingSnap = MutableStateFlow(false)
    val pendingSearchQuery = MutableStateFlow<String?>(null)

    private val _activeTab = MutableStateFlow(MainTargetTab.HOME)
    val activeTab: StateFlow<MainTargetTab> = _activeTab.asStateFlow()

    private val _isSettingsHubVisible = MutableStateFlow(true)
    val isSettingsHubVisible: StateFlow<Boolean> = _isSettingsHubVisible.asStateFlow()

    private val _searchFocusTrigger = MutableStateFlow(0)
    val searchFocusTrigger: StateFlow<Int> = _searchFocusTrigger.asStateFlow()

    fun openTab(tab: MainTargetTab, snap: Boolean = false) {
        pendingSnap.value = snap
        _activeTab.value = tab
        targetTab.value = tab
    }

    fun reportActiveTab(tab: MainTargetTab) {
        _activeTab.value = tab
    }

    fun setSettingsHubVisible(visible: Boolean) {
        _isSettingsHubVisible.value = visible
    }

    fun requestSearchFocus() {
        _searchFocusTrigger.value += 1
    }

    fun submitSearchQuery(query: String) {
        pendingSearchQuery.value = query
        _activeTab.value = MainTargetTab.SEARCH
        targetTab.value = MainTargetTab.SEARCH
    }
}
