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
        _statusMessage.value = "Moved look to top priority"
    }

    fun remove(id: String) {
        if (registry.remove(id)) {
            _statusMessage.value = "Module removed"
        }
    }

    fun readShaderSource(entry: KryptonModuleEntry, filePath: String): String? =
        registry.readShaderSource(entry, filePath)

    fun importFromUri(uri: Uri) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            when (val res = registry.importFromUri(uri)) {
                is KryptonModuleImportResult.Success -> {
                    val warnSuffix = if (res.warnings.isNotEmpty()) {
                        " (${res.warnings.size} warning${if (res.warnings.size == 1) "" else "s"})"
                    } else ""
                    _statusMessage.value = "Added ${res.entry.name} v${res.entry.version}$warnSuffix"
                }
                is KryptonModuleImportResult.Failure -> {
                    _statusMessage.value = res.reason
                }
            }
            _isImporting.value = false
        }
    }

    fun importFromUrl(url: String) {
        if (_isImporting.value) return
        viewModelScope.launch {
            _isImporting.value = true
            when (val res = registry.importFromUrl(url)) {
                is KryptonModuleImportResult.Success -> {
                    val warnSuffix = if (res.warnings.isNotEmpty()) {
                        " (${res.warnings.size} warning${if (res.warnings.size == 1) "" else "s"})"
                    } else ""
                    _statusMessage.value = "Installed ${res.entry.name} v${res.entry.version}$warnSuffix"
                }
                is KryptonModuleImportResult.Failure -> {
                    _statusMessage.value = res.reason
                }
            }
            _isImporting.value = false
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }
}
