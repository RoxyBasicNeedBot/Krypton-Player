// Adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.screens.modules

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.modules.KryptonActiveLook
import dev.roxy.kryptonplayer.core.data.modules.KryptonEndpointProbeResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCatalog
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCatalogState
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCheckResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleImportResult
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleRegistry
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class ModulesViewModel @Inject constructor(
    private val registry: KryptonModuleRegistry,
    private val catalog: KryptonModuleCatalog,
) : ViewModel() {

    val entries: StateFlow<List<KryptonModuleEntry>> = registry.entries
    val activeLook: StateFlow<KryptonActiveLook> = registry.activeLook
    val catalogState: StateFlow<KryptonModuleCatalogState> = catalog.state
    val favouriteIds: StateFlow<Set<String>> = catalog.favouriteIds

    fun refreshCatalog(force: Boolean = false) {
        viewModelScope.launch {
            catalog.refresh(force = force)
        }
    }

    fun toggleFavourite(moduleId: String) {
        catalog.toggleFavourite(moduleId)
    }

    private val _selectedCategory = MutableStateFlow<KryptonModuleCategory?>(null)
    val selectedCategory: StateFlow<KryptonModuleCategory?> = _selectedCategory.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun selectCategory(category: KryptonModuleCategory?) {
        _selectedCategory.value = if (_selectedCategory.value == category) null else category
    }

    fun setEnabled(id: String, enabled: Boolean) {
        registry.setEnabled(id, enabled)
    }

    fun raisePriority(id: String) {
        registry.raisePriority(id)
        _statusMessage.value = "Moved look to top"
    }

    fun setSettingValue(moduleId: String, key: String, value: String) {
        registry.setSettingValue(moduleId, key, value)
    }

    fun resetSettings(moduleId: String) {
        registry.resetSettings(moduleId)
        _statusMessage.value = "Reset module options"
    }

    fun selectBackdropShader(moduleId: String, shaderPath: String) {
        registry.selectBackdropShader(moduleId, shaderPath)
    }

    fun updateOrder(category: KryptonModuleCategory, orderedIds: List<String>) {
        registry.updateOrder(category, orderedIds)
    }

    fun remove(id: String): Boolean {
        val removed = registry.remove(id)
        if (removed) {
            _statusMessage.value = "Module removed"
        }
        return removed
    }

    fun readShaderSource(entry: KryptonModuleEntry, filePath: String): String? =
        registry.readShaderSource(entry, filePath)

    suspend fun probeEndpoint(url: String): KryptonEndpointProbeResult =
        registry.probeEndpoint(url)

    suspend fun checkFromUriResult(uri: Uri): KryptonModuleCheckResult {
        if (!_isImporting.compareAndSet(expect = false, update = true)) {
            return KryptonModuleCheckResult.Failure("Already checking a module")
        }
        return try {
            registry.checkFromUri(uri)
        } finally {
            _isImporting.value = false
        }
    }

    suspend fun checkFromUrlResult(url: String): KryptonModuleCheckResult {
        if (!_isImporting.compareAndSet(expect = false, update = true)) {
            return KryptonModuleCheckResult.Failure("Already checking a module")
        }
        return try {
            registry.checkFromUrl(url)
        } finally {
            _isImporting.value = false
        }
    }

    suspend fun commitPendingImport(
        stagingId: String,
        enableAfterAdd: Boolean,
    ): KryptonModuleImportResult {
        if (!_isImporting.compareAndSet(expect = false, update = true)) {
            return KryptonModuleImportResult.Failure("Already installing a module")
        }
        return try {
            val result = registry.commitPendingImport(stagingId, enableAfterAdd)
            if (result is KryptonModuleImportResult.Success) {
                _statusMessage.value = if (enableAfterAdd) {
                    "Added & enabled ${result.entry.name}"
                } else {
                    "Added ${result.entry.name}"
                }
            }
            result
        } finally {
            _isImporting.value = false
        }
    }

    fun cancelPendingImport(stagingId: String) {
        registry.cancelPendingImport(stagingId)
    }

    fun importFromUri(uri: Uri) {
        if (!_isImporting.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val result = registry.importFromUri(uri)
                _statusMessage.value = when (result) {
                    is KryptonModuleImportResult.Success -> "Added ${result.entry.name}"
                    is KryptonModuleImportResult.Failure -> result.reason
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun importFromUrl(url: String) {
        if (!_isImporting.compareAndSet(expect = false, update = true)) return
        viewModelScope.launch {
            try {
                val result = registry.importFromUrl(url)
                _statusMessage.value = when (result) {
                    is KryptonModuleImportResult.Success -> "Added ${result.entry.name}"
                    is KryptonModuleImportResult.Failure -> result.reason
                }
            } finally {
                _isImporting.value = false
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
