// Adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.screens.modules

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.modules.KryptonActiveLook
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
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
) : ViewModel() {

    val entries: StateFlow<List<KryptonModuleEntry>> = registry.entries
    val activeLook: StateFlow<KryptonActiveLook> = registry.activeLook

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

    suspend fun importFromUriResult(uri: Uri): KryptonModuleImportResult {
        if (_isImporting.value) {
            return KryptonModuleImportResult.Failure("Already checking a module")
        }
        _isImporting.value = true
        return try {
            val result = registry.importFromUri(uri)
            if (result is KryptonModuleImportResult.Success) {
                _statusMessage.value = "Added ${result.entry.name}"
            }
            result
        } finally {
            _isImporting.value = false
        }
    }

    suspend fun importFromUrlResult(url: String): KryptonModuleImportResult {
        if (_isImporting.value) {
            return KryptonModuleImportResult.Failure("Already checking a module")
        }
        _isImporting.value = true
        return try {
            val result = registry.importFromUrl(url)
            if (result is KryptonModuleImportResult.Success) {
                _statusMessage.value = "Added ${result.entry.name}"
            }
            result
        } finally {
            _isImporting.value = false
        }
    }

    fun importFromUri(uri: Uri) {
        if (_isImporting.value) return
        viewModelScope.launch {
            val result = importFromUriResult(uri)
            if (result is KryptonModuleImportResult.Failure) {
                _statusMessage.value = result.reason
            }
        }
    }

    fun importFromUrl(url: String) {
        if (_isImporting.value) return
        viewModelScope.launch {
            val result = importFromUrlResult(url)
            if (result is KryptonModuleImportResult.Failure) {
                _statusMessage.value = result.reason
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
