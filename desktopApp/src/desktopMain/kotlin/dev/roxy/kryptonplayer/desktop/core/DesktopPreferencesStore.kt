package dev.roxy.kryptonplayer.desktop.core

import dev.roxy.kryptonplayer.core.model.ApplicationPreferences
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.model.SearchHistory
import dev.roxy.kryptonplayer.core.model.WatchLaterItem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class WatchLaterEntry(
    val fileId: String,
    val chatId: Long = 0L,
    val messageId: Long = 0L,
    val title: String,
    val subtitle: String = "",
    val fileSize: Long = 0L,
    val durationSeconds: Long = 0L,
    val streamUrl: String = "",
    val artworkUri: String? = null,
    val status: String = "PENDING",
    val progress: Float = 0f,
    val addedAt: Long = System.currentTimeMillis(),
    val downloadedAt: Long? = null,
    val localFilePath: String? = null,
) {
    fun toWatchLaterItem(): WatchLaterItem = WatchLaterItem(
        id = fileId.hashCode().toLong(),
        fileId = fileId,
        chatId = chatId,
        messageId = messageId,
        title = title,
        subtitle = subtitle,
        fileSize = fileSize,
        durationSeconds = durationSeconds,
        streamUrl = streamUrl,
        artworkUri = artworkUri,
        status = status,
        progress = progress,
        addedAt = addedAt,
        downloadedAt = downloadedAt,
        localFilePath = localFilePath,
    )
}

fun WatchLaterItem.toWatchLaterEntry(): WatchLaterEntry = WatchLaterEntry(
    fileId = fileId,
    chatId = chatId,
    messageId = messageId,
    title = title,
    subtitle = subtitle,
    fileSize = fileSize,
    durationSeconds = durationSeconds,
    streamUrl = streamUrl,
    artworkUri = artworkUri,
    status = status,
    progress = progress,
    addedAt = addedAt,
    downloadedAt = downloadedAt,
    localFilePath = localFilePath,
)

@Serializable
data class DesktopLibraryState(
    val watchHistory: Map<String, Long> = emptyMap(),
    val watchLater: List<WatchLaterEntry> = emptyList(),
    val likedCloudIds: Set<String> = emptySet(),
    val customFolders: List<String> = emptyList(),
    val customShortcuts: Map<String, String> = emptyMap(),
    val profileName: String = "Guest",
    val profileAvatarPath: String? = null,
    val approvalToken: String? = null,
    val dismissedReleaseTag: String? = null,
)

/**
 * Atomic JSON-backed datastore under `%LOCALAPPDATA%\KryptonPlayer\datastore\`.
 */
class DesktopPreferencesStore(
    private val datastoreDir: File = DesktopPaths.datastoreDir,
    private val diagnostics: DesktopDiagnostics? = null,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        coerceInputValues = true
    }

    private val appPrefsFile = File(datastoreDir, "app_preferences.json")
    private val playerPrefsFile = File(datastoreDir, "player_preferences.json")
    private val searchHistoryFile = File(datastoreDir, "search_history.json")
    private val libraryStateFile = File(datastoreDir, "library_state.json")

    private val appMutex = Mutex()
    private val playerMutex = Mutex()
    private val searchMutex = Mutex()
    private val libraryMutex = Mutex()

    private val _appPreferences = MutableStateFlow(
        readJsonOrDefault(appPrefsFile, ApplicationPreferences.serializer(), ApplicationPreferences()),
    )
    val appPreferences: StateFlow<ApplicationPreferences> = _appPreferences.asStateFlow()

    private val _playerPreferences = MutableStateFlow(
        readJsonOrDefault(playerPrefsFile, PlayerPreferences.serializer(), PlayerPreferences()),
    )
    val playerPreferences: StateFlow<PlayerPreferences> = _playerPreferences.asStateFlow()

    private val _searchHistory = MutableStateFlow(
        readJsonOrDefault(searchHistoryFile, SearchHistory.serializer(), SearchHistory()),
    )
    val searchHistory: StateFlow<SearchHistory> = _searchHistory.asStateFlow()

    private val _libraryState = MutableStateFlow(
        readJsonOrDefault(libraryStateFile, DesktopLibraryState.serializer(), DesktopLibraryState()),
    )
    val libraryState: StateFlow<DesktopLibraryState> = _libraryState.asStateFlow()

    suspend fun updateAppPreferences(
        transform: (ApplicationPreferences) -> ApplicationPreferences,
    ): ApplicationPreferences = withContext(Dispatchers.IO) {
        appMutex.withLock {
            val updated = transform(_appPreferences.value)
            writeJsonAtomically(appPrefsFile, ApplicationPreferences.serializer(), updated)
            _appPreferences.value = updated
            updated
        }
    }

    suspend fun updatePlayerPreferences(
        transform: (PlayerPreferences) -> PlayerPreferences,
    ): PlayerPreferences = withContext(Dispatchers.IO) {
        playerMutex.withLock {
            val updated = transform(_playerPreferences.value)
            writeJsonAtomically(playerPrefsFile, PlayerPreferences.serializer(), updated)
            _playerPreferences.value = updated
            updated
        }
    }

    suspend fun addSearchQuery(query: String): SearchHistory = withContext(Dispatchers.IO) {
        searchMutex.withLock {
            val updated = _searchHistory.value.addQuery(query)
            if (updated != _searchHistory.value) {
                writeJsonAtomically(searchHistoryFile, SearchHistory.serializer(), updated)
                _searchHistory.value = updated
            }
            updated
        }
    }

    suspend fun removeSearchQuery(query: String): SearchHistory = withContext(Dispatchers.IO) {
        searchMutex.withLock {
            val updated = _searchHistory.value.removeQuery(query)
            writeJsonAtomically(searchHistoryFile, SearchHistory.serializer(), updated)
            _searchHistory.value = updated
            updated
        }
    }

    suspend fun clearSearchHistory(): SearchHistory = withContext(Dispatchers.IO) {
        searchMutex.withLock {
            val updated = _searchHistory.value.clear()
            writeJsonAtomically(searchHistoryFile, SearchHistory.serializer(), updated)
            _searchHistory.value = updated
            updated
        }
    }

    suspend fun updateLibraryState(
        transform: (DesktopLibraryState) -> DesktopLibraryState,
    ): DesktopLibraryState = withContext(Dispatchers.IO) {
        libraryMutex.withLock {
            val updated = transform(_libraryState.value)
            writeJsonAtomically(libraryStateFile, DesktopLibraryState.serializer(), updated)
            _libraryState.value = updated
            updated
        }
    }

    suspend fun savePlaybackPosition(mediaKey: String, positionMs: Long) {
        val cleanKey = mediaKey.trim()
        if (cleanKey.isEmpty()) return
        val safePos = positionMs.coerceAtLeast(0L)
        updateLibraryState { current ->
            val updatedHistory = current.watchHistory.toMutableMap()
            updatedHistory[cleanKey] = safePos
            if (updatedHistory.size > MAX_WATCH_HISTORY_ENTRIES) {
                val excess = updatedHistory.size - MAX_WATCH_HISTORY_ENTRIES
                val keysToDrop = updatedHistory.keys.take(excess)
                keysToDrop.forEach(updatedHistory::remove)
            }
            current.copy(watchHistory = updatedHistory)
        }
    }

    suspend fun toggleLikedCloud(cloudId: String): Boolean {
        val cleanId = cloudId.trim()
        if (cleanId.isEmpty()) return false
        var nowLiked = false
        updateLibraryState { current ->
            val updated = current.likedCloudIds.toMutableSet()
            nowLiked = if (updated.contains(cleanId)) {
                updated.remove(cleanId)
                false
            } else {
                updated.add(cleanId)
                true
            }
            current.copy(likedCloudIds = updated)
        }
        return nowLiked
    }

    suspend fun toggleWatchLater(entry: WatchLaterEntry): Boolean {
        val cleanId = entry.fileId.trim()
        if (cleanId.isEmpty()) return false
        var added = false
        updateLibraryState { current ->
            val existingIdx = current.watchLater.indexOfFirst { it.fileId == cleanId }
            val updated = current.watchLater.toMutableList()
            if (existingIdx >= 0) {
                updated.removeAt(existingIdx)
                added = false
            } else {
                updated.add(0, entry)
                added = true
            }
            current.copy(watchLater = updated)
        }
        return added
    }

    suspend fun addCustomFolder(folderPath: String): Boolean {
        val normalized = folderPath.trim()
        if (normalized.isEmpty()) return false
        var added = false
        updateLibraryState { current ->
            val exists = current.customFolders.any { it.equals(normalized, ignoreCase = true) }
            if (exists) {
                added = false
                current
            } else {
                added = true
                current.copy(customFolders = current.customFolders + normalized)
            }
        }
        return added
    }

    suspend fun removeCustomFolder(folderPath: String) {
        val normalized = folderPath.trim()
        if (normalized.isEmpty()) return
        updateLibraryState { current ->
            current.copy(
                customFolders = current.customFolders.filterNot { it.equals(normalized, ignoreCase = true) },
            )
        }
    }

    suspend fun setShortcut(action: String, shortcut: String) {
        val cleanAction = action.trim()
        if (cleanAction.isEmpty()) return
        updateLibraryState { current ->
            val updated = current.customShortcuts.toMutableMap()
            if (shortcut.isBlank()) {
                updated.remove(cleanAction)
            } else {
                updated[cleanAction] = shortcut.trim()
            }
            current.copy(customShortcuts = updated)
        }
    }

    suspend fun setApprovalToken(token: String?) {
        updateLibraryState { current ->
            current.copy(approvalToken = token?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    suspend fun setDismissedReleaseTag(tag: String?) {
        updateLibraryState { current ->
            current.copy(dismissedReleaseTag = tag?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    suspend fun setProfile(name: String, avatarPath: String? = null) {
        updateLibraryState { current ->
            current.copy(
                profileName = name.trim().ifBlank { "Guest" },
                profileAvatarPath = avatarPath?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
    }

    private fun <T> readJsonOrDefault(
        file: File,
        serializer: KSerializer<T>,
        defaultValue: T,
    ): T {
        if (!file.isFile) return defaultValue
        return runCatching {
            val content = file.readText(Charsets.UTF_8)
            if (content.isBlank()) defaultValue else json.decodeFromString(serializer, content)
        }.onFailure { err ->
            diagnostics?.log("STORE", "WARN", "Failed to read ${file.name}: ${err.message}")
        }.getOrDefault(defaultValue)
    }

    private fun <T> writeJsonAtomically(
        file: File,
        serializer: KSerializer<T>,
        value: T,
    ) {
        runCatching {
            datastoreDir.mkdirs()
            val serialized = json.encodeToString(serializer, value)
            DesktopPaths.writeTextAtomically(file, serialized)
        }.onFailure { err ->
            diagnostics?.log("STORE", "ERROR", "Failed to write ${file.name}: ${err.message}")
        }
    }

    private companion object {
        const val MAX_WATCH_HISTORY_ENTRIES = 2000
    }
}
