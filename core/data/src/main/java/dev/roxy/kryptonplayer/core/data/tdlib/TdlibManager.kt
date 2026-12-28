package dev.roxy.kryptonplayer.core.data.tdlib

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.telephony.TelephonyManager
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.data.reporting.MediaDiagnosticsTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

data class TdlibLogEntry(
    val timestamp: String,
    val level: String, // "INFO", "SUCCESS", "STREAM", "FETCH", "WARN", "ERROR"
    val tag: String = "CORE",
    val message: String,
    val details: String? = null
)

data class TdlibStreamingStats(
    val fileName: String = "Telegram Video",
    val chatId: Long = 0L,
    val messageId: Long = 0L,
    val fileId: String = "",
    val totalBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val isDirectMtproto: Boolean = true,
    val status: String = "Fetching Data..."
)

/**
 * Manages the TDLib client lifecycle and Telegram Bot authentication.
 * Uses official TDLib (github.com/tdlib/td) via MTProto 2.0.
 */
@Singleton
class TdlibManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val TAG = "TdlibManager"
        private const val MAX_LOGS = 300
        private const val PREFS_SESSION_CACHE = "tdlib_session_cache"
        private const val KEY_BOT_TOKEN = "last_bot_token"
        private const val KEY_API_ID = "last_api_id"
        private const val KEY_API_HASH = "last_api_hash"
        private const val KEY_SESSION_ID = "last_session_id"
        private const val KEY_MIGRATED_LEGACY = "migrated_legacy_tdlib_stream"
        private const val LOAD_CHATS_CACHE_TTL_MS = 6L * 60L * 60L * 1000L
    }

    private var client: Client? = null
    private val clientGeneration = AtomicLong(0L)
    @Volatile
    private var pendingCloseLatch: CountDownLatch? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val sessionPrefs by lazy {
        context.getSharedPreferences(PREFS_SESSION_CACHE, Context.MODE_PRIVATE)
    }
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    sealed class AuthState {
        object Idle : AuthState()
        object Initializing : AuthState()
        object Ready : AuthState()
        data class Error(val message: String) : AuthState()
    }

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _liveLogs = MutableStateFlow<List<TdlibLogEntry>>(emptyList())
    val liveLogs: StateFlow<List<TdlibLogEntry>> = _liveLogs.asStateFlow()

    private val _streamingStats = MutableStateFlow<TdlibStreamingStats?>(null)
    val streamingStats: StateFlow<TdlibStreamingStats?> = _streamingStats.asStateFlow()

    private val fileListeners = ConcurrentHashMap<Int, CopyOnWriteArrayList<(TdApi.File) -> Unit>>()
    private val fileErrorListeners = ConcurrentHashMap<Int, CopyOnWriteArrayList<(Int, String) -> Unit>>()
    private val liveLogsLock = Any()
    private val cachedFiles = ConcurrentHashMap<Int, TdApi.File>()
    private val remoteFileIdCache = ConcurrentHashMap<String, Int>()
    private val explicitFullDownloads = ConcurrentHashMap.newKeySet<Int>()
    private val activeStreamingLeases = ConcurrentHashMap<Int, AtomicInteger>()

    @Volatile
    private var lastNetworkOptimizeMs: Long = 0L

    @Volatile
    private var currentSessionId: String = "none"

    @Volatile
    private var sessionModeDescription: String = "Not Initialized"

    @Volatile
    private var sawWaitPhoneNumber: Boolean = false

    @Volatile
    private var sessionWasPreviouslyReady: Boolean = false

    private fun computeSessionId(botToken: String, apiId: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$apiId:${botToken.trim()}".toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "s_$hex"
    }

    private fun resolveSessionDirectory(sessionId: String): File {
        val sessionsRoot = File(context.filesDir, "tdlib_sessions").apply { mkdirs() }
        val sessionDir = File(sessionsRoot, sessionId)
        val hasDb = sessionDir.exists() && File(sessionDir, "td.binlog").exists()
        if (!hasDb && !sessionPrefs.getBoolean(KEY_MIGRATED_LEGACY, false)) {
            val legacyDir = File(context.filesDir, "tdlib_stream")
            if (legacyDir.exists() && legacyDir.isDirectory && !legacyDir.listFiles().isNullOrEmpty()) {
                var moved = false
                if (!sessionDir.exists() || sessionDir.listFiles().isNullOrEmpty()) {
                    runCatching {
                        if (sessionDir.exists()) sessionDir.delete()
                        moved = legacyDir.renameTo(sessionDir)
                    }
                }
                if (moved) {
                    addLog("INFO", "Moved existing TDLib session DB into cache in O(1) ($sessionId)")
                } else {
                    // Fallback: copy ONLY small database/binlog files, never gigabytes of media cache
                    runCatching {
                        if (!sessionDir.exists()) sessionDir.mkdirs()
                        val mediaDirs = setOf(
                            "videos", "documents", "temp", "thumbnails", "stickers",
                            "animations", "profile_photos", "photos", "voice", "video_notes", "music",
                        )
                        legacyDir.listFiles()?.forEach { child ->
                            if (child.isFile && child.length() <= 16L * 1024L * 1024L && !mediaDirs.contains(child.name.lowercase())) {
                                child.copyTo(File(sessionDir, child.name), overwrite = true)
                            }
                        }
                        addLog("INFO", "Migrated TDLib DB files into persistent cache ($sessionId)")
                    }.onFailure { err ->
                        Log.w(TAG, "Legacy TDLib session DB migration skipped: ${err.message}")
                    }
                }
            }
            sessionPrefs.edit().putBoolean(KEY_MIGRATED_LEGACY, true).apply()
        }
        if (!sessionDir.exists()) {
            sessionDir.mkdirs()
        }
        return sessionDir
    }

    private fun publishSessionDiagnostics() {
        MediaDiagnosticsTracker.updateTdlibSessionInfo(
            sessionId = currentSessionId,
            sessionMode = sessionModeDescription,
            cachedFilesCount = cachedFiles.size,
            resolvedChatsCount = resolvedPublicChats.size + channelUsernames.size,
            activeLeasesCount = activeStreamingLeases.values.count { it.get() > 0 },
        )
    }

    private fun restoreCachedUsernames(sessionId: String) {
        val rawJson = sessionPrefs.getString("sess_${sessionId}_usernames", null).orEmpty()
        if (rawJson.isBlank()) return
        runCatching {
            val obj = JSONObject(rawJson)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val idKey = keys.next()
                val chatId = idKey.toLongOrNull() ?: continue
                val username = obj.optString(idKey, "").trim()
                if (username.isNotEmpty()) {
                    registerChannelUsername(chatId, username, persist = false)
                }
            }
        }
    }

    private fun persistChannelUsername(sessionId: String, channelId: Long, username: String) {
        if (sessionId == "none" || sessionId.isBlank()) return
        val absId = kotlin.math.abs(channelId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val key = "sess_${sessionId}_usernames"
        scope.launch {
            runCatching {
                val existing = sessionPrefs.getString(key, null)
                val obj = if (!existing.isNullOrBlank()) JSONObject(existing) else JSONObject()
                val idStr = bareId.toString()
                if (obj.optString(idStr) != username) {
                    if (obj.length() >= 300) {
                        val firstKey = obj.keys().takeIf { it.hasNext() }?.next()
                        if (firstKey != null) obj.remove(firstKey)
                    }
                    obj.put(idStr, username)
                    sessionPrefs.edit().putString(key, obj.toString()).apply()
                }
            }
        }
    }

    fun hasCachedSession(): Boolean {
        val cachedToken = sessionPrefs.getString(KEY_BOT_TOKEN, "").orEmpty()
        val cachedApiId = sessionPrefs.getInt(KEY_API_ID, 0)
        val cachedApiHash = sessionPrefs.getString(KEY_API_HASH, "").orEmpty()
        return cachedToken.isNotBlank() && cachedApiId != 0 && cachedApiHash.isNotBlank()
    }

    fun initializeFromCachedSession(): Boolean {
        val cachedToken = sessionPrefs.getString(KEY_BOT_TOKEN, "").orEmpty()
        val cachedApiId = sessionPrefs.getInt(KEY_API_ID, 0)
        val cachedApiHash = sessionPrefs.getString(KEY_API_HASH, "").orEmpty()
        if (cachedToken.isBlank() || cachedApiId == 0 || cachedApiHash.isBlank()) {
            return false
        }
        addLog("INFO", "Bootstrapping TDLib immediately from cached session...")
        initialize(
            botToken = cachedToken,
            apiId = cachedApiId,
            apiHash = cachedApiHash,
        )
        return true
    }

    fun clearCachedSession() {
        val activeSess = currentSessionId
        sessionPrefs.edit()
            .remove(KEY_BOT_TOKEN)
            .remove(KEY_API_ID)
            .remove(KEY_API_HASH)
            .remove(KEY_SESSION_ID)
            .apply()
        if (activeSess.isNotBlank() && activeSess != "none") {
            sessionPrefs.edit()
                .putBoolean("sess_${activeSess}_ready", false)
                .apply()
        }
        sessionModeDescription = "Session Cleared"
        publishSessionDiagnostics()
    }

    fun getActiveSessionId(): String = currentSessionId

    fun isInitializedFor(botToken: String, apiId: Int, apiHash: String): Boolean {
        val cleanToken = botToken.trim()
        val cleanHash = apiHash.trim()
        if (cleanToken.isBlank() || apiId == 0 || cleanHash.isBlank()) return false
        return (client != null || _authState.value is AuthState.Initializing || _authState.value is AuthState.Ready) &&
            cleanToken == lastBotToken &&
            apiId == lastApiId &&
            cleanHash == lastApiHash
    }

    fun getCachedFile(fileId: Int): TdApi.File? = cachedFiles[fileId]

    fun getCachedRemoteFile(remoteFileId: String): TdApi.File? {
        val normalized = normalizeRemoteFileId(remoteFileId)
        val internalId = remoteFileIdCache[normalized] ?: return null
        return cachedFiles[internalId]?.takeIf {
            (it.local.canBeDownloaded || it.local.isDownloadingCompleted) &&
                (it.size > 0L || it.local.path.isNotEmpty() || it.local.isDownloadingActive)
        }
    }

    private fun normalizeRemoteFileId(remoteFileId: String): String {
        return remoteFileId.trim().replace(' ', '-').replace('+', '-').replace('/', '_').trimEnd('=')
    }

    fun hasPermanentAuthFailure(): Boolean {
        val state = _authState.value
        if (state !is AuthState.Error) return false
        if (lastBotToken.isBlank() || lastApiId == 0 || lastApiHash.isBlank()) return true
        val msg = state.message
        if (msg.startsWith("Native TDLib") || msg.startsWith("Failed to init")) return true
        if (msg.startsWith("Bot auth failed") || msg.startsWith("TDLib parameters error")) {
            return msg.contains("UNAUTHORIZED", ignoreCase = true) ||
                msg.contains("ACCESS_TOKEN", ignoreCase = true) ||
                msg.contains("BOT_METHOD_INVALID", ignoreCase = true) ||
                msg.contains("API_ID", ignoreCase = true) ||
                msg.contains("API_HASH", ignoreCase = true) ||
                msg.contains("401") ||
                msg.contains("400")
        }
        return false
    }

    suspend fun awaitReady(timeoutMs: Long = 15_000L): Boolean {
        if (isReady()) return true
        if (hasPermanentAuthFailure()) return false
        val state = _authState.value
        val hasCreds = lastBotToken.isNotBlank() && lastApiId != 0 && lastApiHash.isNotBlank()
        if (hasCreds && state is AuthState.Error) {
            reconnect()
        } else if (hasCreds && state is AuthState.Idle) {
            initialize(lastBotToken, lastApiId, lastApiHash)
        } else if (state is AuthState.Idle) {
            initializeFromCachedSession()
        }
        // Fail fast if no credentials or cached session kicked off initialization.
        if (_authState.value is AuthState.Idle) return false
        withTimeoutOrNull(timeoutMs) {
            authState.filter { it is AuthState.Ready || hasPermanentAuthFailure() }.first()
        }
        return isReady()
    }

    fun markExplicitFullDownload(fileId: Int) {
        explicitFullDownloads.add(fileId)
        keepStreamingDownload(fileId)
    }

    fun unmarkExplicitFullDownload(fileId: Int) {
        explicitFullDownloads.remove(fileId)
    }

    fun isExplicitFullDownload(fileId: Int): Boolean = explicitFullDownloads.contains(fileId)

    fun hasActiveFullDownload(): Boolean = explicitFullDownloads.isNotEmpty()

    private var lastBotToken: String = ""
    private var lastApiId: Int = 0
    private var lastApiHash: String = ""

    private fun updateAuthState(newState: AuthState) {
        _authState.value = newState
        val credentialsOk = lastBotToken.isNotBlank() && lastApiId != 0 && lastApiHash.isNotBlank()
        when (newState) {
            is AuthState.Idle -> MediaDiagnosticsTracker.updateTdlibState("Idle", credentialsOk)
            is AuthState.Initializing -> MediaDiagnosticsTracker.updateTdlibState("Initializing", credentialsOk)
            is AuthState.Ready -> MediaDiagnosticsTracker.updateTdlibState("Ready", credentialsOk, nativeLoaded = true, lastError = "")
            is AuthState.Error -> MediaDiagnosticsTracker.updateTdlibState(
                authState = "Error",
                credentialsConfigured = credentialsOk,
                nativeLoaded = !newState.message.startsWith("Native TDLib"),
                lastError = newState.message,
            )
        }
    }

    fun addLog(level: String, message: String, tag: String = "CORE", details: String? = null) {
        val entry = TdlibLogEntry(
            timestamp = timeFormat.format(Date()),
            level = level,
            tag = tag,
            message = message,
            details = details,
        )
        synchronized(liveLogsLock) {
            val updated = (_liveLogs.value + entry).let { list ->
                if (list.size > MAX_LOGS) list.takeLast(MAX_LOGS) else list
            }
            _liveLogs.value = updated
        }
        MediaDiagnosticsTracker.recordTdlibEvent(level, tag, message)
    }

    fun updateStreamingStats(
        fileName: String,
        chatId: Long,
        messageId: Long,
        fileId: String,
        totalBytes: Long,
        downloadedBytes: Long,
        isDirectMtproto: Boolean,
        status: String
    ) {
        _streamingStats.value = TdlibStreamingStats(
            fileName = fileName,
            chatId = chatId,
            messageId = messageId,
            fileId = fileId,
            totalBytes = totalBytes,
            downloadedBytes = downloadedBytes,
            isDirectMtproto = isDirectMtproto,
            status = status
        )
        MediaDiagnosticsTracker.updateTdlibStreamStatus("$status ($fileName, $downloadedBytes/$totalBytes)")
    }

    fun updateStreamingProgress(downloadedBytes: Long, totalBytes: Long) {
        val current = _streamingStats.value ?: return
        val nextTotal = if (totalBytes > 0) totalBytes else current.totalBytes
        val nextStatus = if (downloadedBytes >= nextTotal && nextTotal > 0) "Completed" else "Streaming Chunks..."
        _streamingStats.value = current.copy(
            downloadedBytes = downloadedBytes,
            totalBytes = nextTotal,
            status = nextStatus
        )
        MediaDiagnosticsTracker.updateTdlibStreamStatus("$nextStatus (${current.fileName}, $downloadedBytes/$nextTotal)")
    }

    fun clearStreamingStats() {
        _streamingStats.value = null
        MediaDiagnosticsTracker.updateTdlibStreamStatus("Idle")
    }

    fun clearLogs() {
        _liveLogs.value = emptyList()
        addLog("INFO", "Logs cleared by user", "SYS")
    }

    fun registerFileListener(fileId: Int, listener: (TdApi.File) -> Unit) {
        val list = fileListeners.computeIfAbsent(fileId) { CopyOnWriteArrayList() }
        list.addIfAbsent(listener)
        cachedFiles[fileId]?.let { listener(it) }
    }

    fun unregisterFileListener(fileId: Int, listener: ((TdApi.File) -> Unit)? = null) {
        if (listener != null) {
            fileListeners[fileId]?.remove(listener)
            if (fileListeners[fileId]?.isEmpty() == true) {
                fileListeners.remove(fileId)
            }
        } else {
            fileListeners.remove(fileId)
        }
    }

    fun registerFileErrorListener(fileId: Int, listener: (Int, String) -> Unit) {
        val list = fileErrorListeners.computeIfAbsent(fileId) { CopyOnWriteArrayList() }
        list.addIfAbsent(listener)
    }

    fun unregisterFileErrorListener(fileId: Int, listener: ((Int, String) -> Unit)? = null) {
        if (listener != null) {
            fileErrorListeners[fileId]?.remove(listener)
            if (fileErrorListeners[fileId]?.isEmpty() == true) {
                fileErrorListeners.remove(fileId)
            }
        } else {
            fileErrorListeners.remove(fileId)
        }
    }

    fun invalidateFileCache(tdlibFileId: Int?, remoteFileId: String? = null) {
        if (tdlibFileId != null) {
            cachedFiles.remove(tdlibFileId)
            remoteFileIdCache.entries.removeIf { it.value == tdlibFileId }
        }
        if (!remoteFileId.isNullOrBlank()) {
            remoteFileIdCache.remove(normalizeRemoteFileId(remoteFileId))
        }
    }

    /**
     * Initializes TDLib and authenticates directly as a Bot via MTProto.
     */
    @Synchronized
    fun initialize(botToken: String, apiId: Int, apiHash: String) {
        val effectiveBotToken = botToken.trim()
        val effectiveApiId = if (apiId != 0) apiId else 0
        val effectiveApiHash = apiHash.trim()

        val credentialsChanged = effectiveBotToken != lastBotToken ||
            effectiveApiId != lastApiId ||
            effectiveApiHash != lastApiHash

        if (effectiveBotToken.isBlank() || effectiveApiId == 0 || effectiveApiHash.isBlank()) {
            lastBotToken = effectiveBotToken
            lastApiId = effectiveApiId
            lastApiHash = effectiveApiHash
            Log.w(TAG, "Cannot init TDLib: missing credentials")
            addLog("WARN", "Cannot init TDLib: Telegram API credentials missing")
            updateAuthState(AuthState.Error("Missing Telegram API credentials"))
            return
        }

        val sessionChanged = lastBotToken != "" && credentialsChanged
        val nextSessionId = if (effectiveBotToken.isNotBlank() && effectiveApiId != 0) {
            computeSessionId(effectiveBotToken, effectiveApiId)
        } else {
            "none"
        }

        if (client != null || _authState.value is AuthState.Initializing || _authState.value is AuthState.Ready) {
            if (!credentialsChanged) {
                Log.d(TAG, "TDLib already initializing or ready ($nextSessionId), ignoring duplicate call")
                return
            }
            Log.i(TAG, "Telegram credentials updated ($currentSessionId -> $nextSessionId); switching TDLib session")
            shutdown()
        }

        lastBotToken = effectiveBotToken
        lastApiId = effectiveApiId
        lastApiHash = effectiveApiHash
        currentSessionId = nextSessionId
        sawWaitPhoneNumber = false
        sessionWasPreviouslyReady = sessionPrefs.getBoolean("sess_${nextSessionId}_ready", false)
        sessionModeDescription = if (sessionWasPreviouslyReady) {
            "Resuming Cached Session"
        } else {
            "Creating New Session"
        }
        sessionPrefs.edit()
            .putString(KEY_BOT_TOKEN, effectiveBotToken)
            .putInt(KEY_API_ID, effectiveApiId)
            .putString(KEY_API_HASH, effectiveApiHash)
            .putString(KEY_SESSION_ID, nextSessionId)
            .apply()
        restoreCachedUsernames(nextSessionId)

        updateAuthState(AuthState.Initializing)
        addLog(
            "INFO",
            if (sessionWasPreviouslyReady) {
                "Restoring cached TDLib session ($nextSessionId, API ID: $apiId)..."
            } else if (sessionChanged) {
                "Initializing switched TDLib account session ($nextSessionId, API ID: $apiId)..."
            } else {
                "Initializing new Telegram MTProto 2.0 session ($nextSessionId, API ID: $apiId)..."
            },
        )
        Log.i(TAG, "[TDLIB] Initializing TDLib Direct MTProto client (session=$nextSessionId)...")
        publishSessionDiagnostics()

        try {
            try {
                Client.execute(TdApi.SetLogVerbosityLevel(0))
            } catch (e: Throwable) {
                Log.w(TAG, "Native TDLib (libtdjni.so) not available on this device: ${e.message}")
                addLog("WARN", "Native TDLib (libtdjni.so) not loaded. Cloudflare fallback active.")
                updateAuthState(AuthState.Error("Native TDLib not loaded"))
                return
            }

            val gen = clientGeneration.incrementAndGet()
            client = Client.create({ update ->
                handleUpdate(gen, update, effectiveBotToken, effectiveApiId, effectiveApiHash)
            }, { e ->
                if (gen == clientGeneration.get()) {
                    Log.e(TAG, "TDLib update exception", e)
                    addLog("ERROR", "TDLib update exception: ${e.message}")
                    updateAuthState(AuthState.Error("TDLib error: ${e.message}"))
                }
            }, { e ->
                Log.e(TAG, "TDLib default exception", e)
                addLog("WARN", "TDLib exception: ${e.message}")
            })
            addLog("SUCCESS", "TDLib native MTProto client instance created")
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to create TDLib client", e)
            addLog("ERROR", "Failed to create native TDLib client: ${e.message}")
            updateAuthState(AuthState.Error("Failed to init TDLib: ${e.message}"))
        }
    }

    @Synchronized
    fun reconnect() {
        if (lastBotToken.isNotEmpty() && lastApiId != 0 && lastApiHash.isNotEmpty()) {
            addLog("INFO", "Reconnecting TDLib MTProto session...")
            shutdown()
            initialize(lastBotToken, lastApiId, lastApiHash)
        } else {
            addLog("WARN", "Cannot reconnect: No cached Telegram bot credentials")
        }
    }

    private fun handleUpdate(gen: Long, update: TdApi.Object, botToken: String, apiId: Int, apiHash: String) {
        if (gen != clientGeneration.get()) {
            val authClosed = (update as? TdApi.UpdateAuthorizationState)?.authorizationState is TdApi.AuthorizationStateClosed
            if (authClosed) {
                pendingCloseLatch?.countDown()
            }
            return
        }
        when (update) {
            is TdApi.UpdateAuthorizationState -> {
                handleAuthState(gen, update.authorizationState, botToken, apiId, apiHash)
            }
            is TdApi.UpdateFile -> {
                val file = update.file
                cachedFiles[file.id] = file
                fileListeners[file.id]?.forEach { it(file) }
                if (file.local.isDownloadingCompleted && (file.size > 250_000L || isExplicitFullDownload(file.id))) {
                    addLog("SUCCESS", "File download completed: id=${file.id}, size=${file.size} bytes")
                }
            }
            else -> {
                val updateName = update::class.java.simpleName
                if (updateName.isNotEmpty() && updateName != "Object") {
                    Log.v(TAG, "TDLib update: $updateName")
                }
            }
        }
    }

    private fun handleAuthState(
        gen: Long,
        state: TdApi.AuthorizationState,
        botToken: String,
        apiId: Int,
        apiHash: String
    ) {
        val stateName = state::class.java.simpleName
        Log.d(TAG, "TDLib Auth State: $stateName")
        addLog("INFO", "Auth State: $stateName")

        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                try {
                    val activeSessionId = currentSessionId.ifBlank { computeSessionId(botToken, apiId) }
                    val tdDirectory = resolveSessionDirectory(activeSessionId)
                    val hasExistingBinlog = File(tdDirectory, "td.binlog").exists()

                    val params = TdApi.SetTdlibParameters().apply {
                        databaseDirectory = tdDirectory.absolutePath
                        useFileDatabase = true
                        useChatInfoDatabase = true
                        useMessageDatabase = true
                        useSecretChats = false
                        this.apiId = apiId
                        this.apiHash = apiHash
                        systemLanguageCode = "en"
                        deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"
                        systemVersion = Build.VERSION.RELEASE
                        applicationVersion = "1.0"
                    }

                    addLog("INFO", "SetTdlibParameters (session=$activeSessionId, cachedDb=$hasExistingBinlog)...")
                    client?.send(params) { result ->
                        if (result is TdApi.Error) {
                            Log.e(TAG, "SetTdlibParameters error: ${result.code} - ${result.message}")
                            addLog("ERROR", "SetTdlibParameters error: ${result.message}")
                            updateAuthState(AuthState.Error("TDLib parameters error (${result.code}): ${result.message}"))
                        } else {
                            addLog("SUCCESS", "SetTdlibParameters accepted (session=$activeSessionId)")
                        }
                    }
                } catch (t: Throwable) {
                    val msg = t.message ?: t.javaClass.simpleName
                    Log.e(TAG, "SetTdlibParameters setup failed: $msg", t)
                    addLog("ERROR", "SetTdlibParameters setup failed: $msg")
                    updateAuthState(AuthState.Error("TDLib parameters setup error: $msg"))
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                sawWaitPhoneNumber = true
                Log.i(TAG, "Authenticating TDLib as Bot...")
                addLog("INFO", "Authenticating Bot token with Telegram MTProto servers...")
                client?.send(TdApi.CheckAuthenticationBotToken(botToken)) { result ->
                    if (result is TdApi.Error) {
                        Log.e(TAG, "Bot auth error: ${result.code} - ${result.message}")
                        addLog("ERROR", "Bot auth failed (${result.code}): ${result.message}")
                        updateAuthState(AuthState.Error("Bot auth failed (${result.code}): ${result.message}"))
                    } else {
                        addLog("SUCCESS", "Bot token verified by Telegram MTProto")
                    }
                }
            }

            is TdApi.AuthorizationStateReady -> {
                val activeSessionId = currentSessionId
                val resumedFromCache = !sawWaitPhoneNumber && sessionWasPreviouslyReady
                sessionModeDescription = if (resumedFromCache) {
                    "Resumed from Cached Session"
                } else {
                    "New Session Created & Cached"
                }
                sessionPrefs.edit()
                    .putBoolean("sess_${activeSessionId}_ready", true)
                    .apply()
                Log.i(TAG, "[TDLIB] Ready ($sessionModeDescription, session=$activeSessionId)")
                addLog(
                    "SUCCESS",
                    if (resumedFromCache) {
                        "TDLib Ready! Resumed cached session without re-auth ($activeSessionId)"
                    } else {
                        "TDLib Ready! New session created & cached on disk ($activeSessionId)"
                    },
                )
                CrashBreadcrumbs.recordSystem("TDLib", "$sessionModeDescription ($activeSessionId)")
                updateAuthState(AuthState.Ready)
                publishSessionDiagnostics()

                // Unlock maximum high-speed network bandwidth in TDLib MTProto engine (Nagram/CherryGram boost)
                optimizeNetworkForDownload(force = true)
                client?.send(TdApi.SetOption("storage_max_files_size", TdApi.OptionValueInteger(50L * 1024 * 1024 * 1024L)), null)
                client?.send(TdApi.SetOption("storage_max_file_count", TdApi.OptionValueInteger(100000L)), null)
                client?.send(TdApi.SetOption("storage_immunity_delay", TdApi.OptionValueInteger(86400L)), null)
                client?.send(TdApi.SetOption("reuse_uploaded_photos_by_hash", TdApi.OptionValueBoolean(true)), null)
                addLog("SUCCESS", "TDLib MTProto high-speed unmetered mode & booster options enabled")

                val now = System.currentTimeMillis()
                val lastChatsSync = sessionPrefs.getLong("sess_${activeSessionId}_last_chats_sync", 0L)
                val shouldSyncFullChats = !resumedFromCache || (now - lastChatsSync) > LOAD_CHATS_CACHE_TTL_MS
                if (shouldSyncFullChats) {
                    try {
                        client?.send(TdApi.LoadChats(TdApi.ChatListMain(), 100)) { result ->
                            if (result is TdApi.Ok) {
                                sessionPrefs.edit().putLong("sess_${activeSessionId}_last_chats_sync", System.currentTimeMillis()).apply()
                                addLog("INFO", "Synced recent Telegram chats into TDLib cache")
                                publishSessionDiagnostics()
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "LoadChats error: ${e.message}")
                    }
                } else {
                    addLog("INFO", "Skipped redundant LoadChats (session chat cache is warm)")
                }
            }

            is TdApi.AuthorizationStateClosed -> {
                pendingCloseLatch?.countDown()
                if (gen == clientGeneration.get()) {
                    Log.i(TAG, "TDLib session closed")
                    addLog("WARN", "TDLib session closed")
                    updateAuthState(AuthState.Idle)
                    client = null
                }
            }
        }
    }

    private val channelUsernames = java.util.concurrent.ConcurrentHashMap<Long, String>()
    private val resolvedPublicChats = java.util.concurrent.ConcurrentHashMap<String, TdApi.Chat>()
    private val resolvedChatsById = java.util.concurrent.ConcurrentHashMap<Long, TdApi.Chat>()
    private val failedPublicChatSearches = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val inFlightPublicChatSearches = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.CopyOnWriteArrayList<(TdApi.Chat?) -> Unit>>()
    private val failedChats = java.util.concurrent.ConcurrentHashMap<Long, Long>()

    private fun invalidateResolvedChat(chatId: Long) {
        val absId = kotlin.math.abs(chatId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val fullId = 1000000000000L + bareId
        resolvedChatsById.remove(chatId)
        resolvedChatsById.remove(-chatId)
        resolvedChatsById.remove(bareId)
        resolvedChatsById.remove(-bareId)
        resolvedChatsById.remove(fullId)
        resolvedChatsById.remove(-fullId)
    }

    private fun cacheResolvedChat(chat: TdApi.Chat) {
        resolvedChatsById[chat.id] = chat
        val absId = kotlin.math.abs(chat.id)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val fullId = 1000000000000L + bareId
        resolvedChatsById[bareId] = chat
        resolvedChatsById[-bareId] = chat
        resolvedChatsById[fullId] = chat
        resolvedChatsById[-fullId] = chat
    }

    fun registerChannelUsername(channelId: Long, username: String, persist: Boolean = true) {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
        if (clean.isNotEmpty()) {
            val absId = kotlin.math.abs(channelId)
            val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
            val fullId = 1000000000000L + bareId
            channelUsernames[bareId] = clean
            channelUsernames[-bareId] = clean
            channelUsernames[fullId] = clean
            channelUsernames[-fullId] = clean
            channelUsernames[channelId] = clean
            channelUsernames[-channelId] = clean
            if (persist) {
                persistChannelUsername(currentSessionId, channelId, clean)
            }
            publishSessionDiagnostics()
        }
    }

    fun getRegisteredChannelUsername(channelId: Long): String? {
        channelUsernames[channelId]?.let { return it }
        channelUsernames[-channelId]?.let { return it }
        val absId = kotlin.math.abs(channelId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val fullId = 1000000000000L + bareId
        channelUsernames[bareId]?.let { return it }
        channelUsernames[-bareId]?.let { return it }
        channelUsernames[fullId]?.let { return it }
        channelUsernames[-fullId]?.let { return it }
        return null
    }

    fun getResolvedChat(username: String): TdApi.Chat? {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim().lowercase()
        return resolvedPublicChats[clean]
    }

    fun getResolvedChat(channelId: Long): TdApi.Chat? {
        resolvedChatsById[channelId]?.let { return it }
        val absId = kotlin.math.abs(channelId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val fullId = 1000000000000L + bareId
        resolvedChatsById[bareId]?.let { return it }
        resolvedChatsById[-bareId]?.let { return it }
        resolvedChatsById[fullId]?.let { return it }
        resolvedChatsById[-fullId]?.let { return it }
        return null
    }

    fun isChannelResolved(channelId: Long): Boolean {
        if (getResolvedChat(channelId) != null) return true
        val u = getRegisteredChannelUsername(channelId)
        return !u.isNullOrEmpty() && getResolvedChat(u) != null
    }

    /**
     * Ensures that a chat exists and is loaded in TDLib's internal database cache.
     * Prevents 'Chat not found' errors when querying messages.
     */
    fun ensureChat(chatId: Long, forceRefresh: Boolean = false, callback: ((Boolean) -> Unit)? = null) {
        val c = client
        if (c == null || _authState.value != AuthState.Ready) {
            callback?.invoke(false)
            return
        }

        if (!forceRefresh) {
            if (getResolvedChat(chatId) != null) {
                callback?.invoke(true)
                return
            }
            val lastFailed = failedChats[chatId]
            if (lastFailed != null && System.currentTimeMillis() - lastFailed < 5_000L) {
                callback?.invoke(false)
                return
            }
        } else {
            val absId = kotlin.math.abs(chatId)
            val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
            val fullId = 1000000000000L + bareId
            resolvedChatsById.remove(chatId)
            resolvedChatsById.remove(-chatId)
            resolvedChatsById.remove(bareId)
            resolvedChatsById.remove(-bareId)
            resolvedChatsById.remove(fullId)
            resolvedChatsById.remove(-fullId)
            failedChats.remove(chatId)
            failedChats.remove(-chatId)
            failedChats.remove(bareId)
            failedChats.remove(-bareId)
        }

        val knownUsername = getRegisteredChannelUsername(chatId)
        if (!knownUsername.isNullOrEmpty()) {
            val key = knownUsername.lowercase()
            if (!forceRefresh && resolvedPublicChats.containsKey(key)) {
                callback?.invoke(true)
                return
            }
            searchPublicChat(knownUsername, forceRefresh = forceRefresh) { pubChat ->
                if (pubChat != null) {
                    failedChats.remove(chatId)
                    addLog("SUCCESS", "Resolved supergroup chat via public username: @$knownUsername (id=$chatId)")
                    callback?.invoke(true)
                } else {
                    checkChatOrContinue(chatId, callback)
                }
            }
        } else {
            checkChatOrContinue(chatId, callback)
        }
    }

    suspend fun ensureChatSuspend(chatId: Long, forceRefresh: Boolean = false): Boolean = withTimeoutOrNull(8000L) {
        if (!isReady()) {
            withTimeoutOrNull(4000L) {
                authState.filter { it is AuthState.Ready }.first()
            }
        }
        if (!isReady()) return@withTimeoutOrNull false

        suspendCancellableCoroutine { cont ->
            ensureChat(chatId, forceRefresh) { ok ->
                if (cont.isActive) cont.resume(ok)
            }
        }
    } ?: false

    private fun checkChatOrContinue(chatId: Long, callback: ((Boolean) -> Unit)?) {
        val c = client ?: run {
            callback?.invoke(false)
            return
        }
        c.send(TdApi.GetChat(chatId)) { res ->
            if (res is TdApi.Chat) {
                cacheResolvedChat(res)
                failedChats.remove(chatId)
                callback?.invoke(true)
            } else {
                continueChatCreation(chatId, callback)
            }
        }
    }

    private fun continueChatCreation(chatId: Long, callback: ((Boolean) -> Unit)?) {
        val c = client ?: run {
            callback?.invoke(false)
            return
        }
        val absId = kotlin.math.abs(chatId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val isSupergroup = (absId > 1000000000000L) || (getRegisteredChannelUsername(chatId) != null)

        if (isSupergroup) {
            c.send(TdApi.CreateSupergroupChat(bareId, false)) { res2 ->
                if (res2 is TdApi.Chat) {
                    val chat = res2 as TdApi.Chat
                    cacheResolvedChat(chat)
                    failedChats.remove(chatId)
                    failedChats.remove(-chatId)
                    failedChats.remove(bareId)
                    failedChats.remove(-bareId)
                    addLog("SUCCESS", "Fetched supergroup/channel from server: $bareId")
                    callback?.invoke(true)
                } else {
                    // Fallback with force = true: create local chat entity in TDLib and query server info
                    c.send(TdApi.CreateSupergroupChat(bareId, true)) { res3 ->
                        if (res3 is TdApi.Chat) {
                            val chat = res3 as TdApi.Chat
                            // Do not mark forced local stub as resolved in resolvedChatsById until server confirms access.
                            failedChats.remove(chatId)
                            failedChats.remove(-chatId)
                            failedChats.remove(bareId)
                            failedChats.remove(-bareId)
                            addLog("SUCCESS", "Created supergroup/channel entity (forced): $bareId (chatId=${chat.id})")
                            c.send(TdApi.GetSupergroup(bareId), null)
                            c.send(TdApi.GetSupergroupFullInfo(bareId), null)
                            callback?.invoke(true)
                        } else {
                            failedChats[chatId] = System.currentTimeMillis()
                            callback?.invoke(false)
                        }
                    }
                }
            }
        } else if (chatId > 0) {
            // Private chat with a user (e.g. Bot <-> User chat)
            c.send(TdApi.CreatePrivateChat(chatId, false)) { createRes ->
                if (createRes is TdApi.Chat) {
                    cacheResolvedChat(createRes)
                    failedChats.remove(chatId)
                    addLog("SUCCESS", "Fetched private chat from server: $chatId")
                    callback?.invoke(true)
                } else {
                    c.send(TdApi.CreatePrivateChat(chatId, true)) { res2 ->
                        val ok = res2 is TdApi.Chat
                        if (ok) {
                            cacheResolvedChat(res2 as TdApi.Chat)
                            failedChats.remove(chatId)
                            addLog("SUCCESS", "Created private chat in TDLib: $chatId")
                        } else {
                            failedChats[chatId] = System.currentTimeMillis()
                        }
                        callback?.invoke(ok)
                    }
                }
            }
        } else if (chatId < 0) {
            // Basic group
            c.send(TdApi.CreateBasicGroupChat(absId, false)) { createRes ->
                if (createRes is TdApi.Chat) {
                    cacheResolvedChat(createRes)
                    failedChats.remove(chatId)
                    callback?.invoke(true)
                } else {
                    c.send(TdApi.CreateBasicGroupChat(absId, true)) { res2 ->
                        val ok = res2 is TdApi.Chat
                        if (ok) {
                            cacheResolvedChat(res2 as TdApi.Chat)
                            failedChats.remove(chatId)
                        } else {
                            failedChats[chatId] = System.currentTimeMillis()
                        }
                        callback?.invoke(ok)
                    }
                }
            }
        } else {
            callback?.invoke(false)
        }
    }

    /**
     * Searches and resolves a public channel or group by username (e.g. @channel or channel),
     * ensuring TDLib caches the chat, supergroup info, and access hash for subsequent calls.
     * Caches resolved chats in memory and deduplicates concurrent in-flight requests.
     */
    fun searchPublicChat(username: String, forceRefresh: Boolean = false, callback: ((TdApi.Chat?) -> Unit)? = null) {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
        if (clean.isEmpty()) {
            callback?.invoke(null)
            return
        }
        val key = clean.lowercase()

        // 1. Fast memory cache hit (0ms) unless force refresh is explicitly requested
        if (!forceRefresh) {
            resolvedPublicChats[key]?.let { cachedChat ->
                callback?.invoke(cachedChat)
                return
            }

            // Negative cache hit: avoid hammering TDLib with failed public chat lookups within 10s
            val lastFailed = failedPublicChatSearches[key]
            if (lastFailed != null && (System.currentTimeMillis() - lastFailed < 10_000L)) {
                callback?.invoke(null)
                return
            }
        } else {
            resolvedPublicChats.remove(key)
            failedPublicChatSearches.remove(key)
        }

        val c = client
        if (c == null || _authState.value != AuthState.Ready) {
            callback?.invoke(null)
            return
        }

        // 2. In-flight request deduplication: queue subsequent concurrent callers
        var isFirstCaller = false
        synchronized(inFlightPublicChatSearches) {
            val pendingList = inFlightPublicChatSearches[key]
            if (pendingList != null) {
                if (callback != null) pendingList.add(callback)
                return
            } else {
                val newList = java.util.concurrent.CopyOnWriteArrayList<(TdApi.Chat?) -> Unit>()
                if (callback != null) newList.add(callback)
                inFlightPublicChatSearches[key] = newList
                isFirstCaller = true
            }
        }

        if (!isFirstCaller) return

        c.send(TdApi.SearchPublicChat(clean)) { res ->
            val pendingCallbacks = synchronized(inFlightPublicChatSearches) {
                inFlightPublicChatSearches.remove(key)
            }
            if (res is TdApi.Chat) {
                failedPublicChatSearches.remove(key)
                addLog("SUCCESS", "Resolved public channel: @$clean (id=${res.id})")
                resolvedPublicChats[key] = res
                cacheResolvedChat(res)
                registerChannelUsername(res.id, clean)
                pendingCallbacks?.forEach { cb ->
                    try { cb(res) } catch (e: Exception) { Log.e(TAG, "Callback error in searchPublicChat", e) }
                }
            } else {
                failedPublicChatSearches[key] = System.currentTimeMillis()
                val err = res as? TdApi.Error
                if (err != null) {
                    Log.w(TAG, "SearchPublicChat failed for @$clean: ${err.code} - ${err.message}")
                }
                pendingCallbacks?.forEach { cb ->
                    try { cb(null) } catch (e: Exception) { Log.e(TAG, "Callback error in searchPublicChat", e) }
                }
            }
        }
    }

    suspend fun searchPublicChatSuspend(username: String, forceRefresh: Boolean = false): TdApi.Chat? = withTimeoutOrNull(5000L) {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
        if (clean.isEmpty()) return@withTimeoutOrNull null

        val key = clean.lowercase()
        if (!forceRefresh) {
            resolvedPublicChats[key]?.let { return@withTimeoutOrNull it }
        }

        if (!isReady()) {
            withTimeoutOrNull(4000L) {
                authState.filter { it is AuthState.Ready }.first()
            }
        }
        if (!isReady()) return@withTimeoutOrNull null

        suspendCancellableCoroutine { cont ->
            searchPublicChat(clean, forceRefresh) { chat ->
                if (cont.isActive) cont.resume(chat)
            }
        }
    }

    /**
     * Resolves a Telegram remote file ID (e.g. BQACAgU...) directly into a TDLib File object.
     * Modeled after Nagram and CherryGram pure MTProto resolution:
     * Tries untyped FileType (Temp) first to avoid type mismatch restrictions, then falls back to Video and Document.
     * Sanitizes Base64URL encoding so '+' and '/' are converted to '-' and '_', testing unpadded and padded variants.
     */
    fun getRemoteFile(remoteFileId: String, callback: ((TdApi.File?) -> Unit)? = null) {
        val c = client
        if (c == null || _authState.value != AuthState.Ready) {
            addLog("WARN", "getRemoteFile failed: TDLib not ready")
            callback?.invoke(null)
            return
        }

        val urlSafeClean = normalizeRemoteFileId(remoteFileId)
        if (urlSafeClean.isEmpty()) {
            callback?.invoke(null)
            return
        }

        getCachedRemoteFile(urlSafeClean)?.let { cached ->
            callback?.invoke(cached)
            return
        }

        val padded = when (urlSafeClean.length % 4) {
            2 -> urlSafeClean + "=="
            3 -> urlSafeClean + "="
            else -> urlSafeClean
        }

        val attempts = ArrayList<Pair<String, TdApi.FileType?>>(4).apply {
            add(urlSafeClean to null)
            if (padded != urlSafeClean) {
                add(padded to null)
            }
            add(urlSafeClean to TdApi.FileTypeVideo())
            add(urlSafeClean to TdApi.FileTypeDocument())
        }

        fun tryAttempt(index: Int, lastError: TdApi.Error?) {
            if (index >= attempts.size) {
                Log.w(TAG, "GetRemoteFile error ($urlSafeClean): ${lastError?.code} - ${lastError?.message}")
                addLog("WARN", "GetRemoteFile error: ${lastError?.message}")
                callback?.invoke(null)
                return
            }
            val (candidateId, fileType) = attempts[index]
            c.send(TdApi.GetRemoteFile(candidateId, fileType)) { result ->
                if (result is TdApi.File) {
                    cachedFiles[result.id] = result
                    if (result.local.canBeDownloaded || result.local.isDownloadingCompleted || result.size > 0L) {
                        remoteFileIdCache[urlSafeClean] = result.id
                    }
                    addLog("SUCCESS", "Resolved remote file: id=${result.id}, size=${result.size}")
                    callback?.invoke(result)
                } else {
                    tryAttempt(index + 1, (result as? TdApi.Error) ?: lastError)
                }
            }
        }

        tryAttempt(0, null)
    }

    fun getMessage(chatId: Long, messageId: Long, callback: ((TdApi.Message?) -> Unit)? = null) {
        val c = client
        if (c == null || _authState.value != AuthState.Ready) {
            addLog("WARN", "getMessage failed: TDLib not ready (chatId=$chatId, messageId=$messageId)")
            callback?.invoke(null)
            return
        }

        val isAlreadyShifted = (messageId >= 1_048_576L) && ((messageId and 0xFFFFFL) == 0L)
        val shiftedId = if (isAlreadyShifted) messageId else (messageId shl 20)
        val rawId = if (isAlreadyShifted) (messageId shr 20) else messageId

        val absId = kotlin.math.abs(chatId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val isSupergroup = (absId > 1000000000000L) || (getRegisteredChannelUsername(chatId) != null)
        val effectiveChatId = if (isSupergroup && chatId > 0) {
            -(1000000000000L + bareId)
        } else {
            chatId
        }

        fun tryRawIdFallbackOrError(errorMsg: String, onComplete: () -> Unit) {
            if (shiftedId != rawId) {
                c.send(TdApi.GetMessage(effectiveChatId, rawId)) { rawRes ->
                    if (rawRes is TdApi.Message) {
                        addLog("SUCCESS", "Resolved Telegram message with raw ID: $effectiveChatId / $rawId")
                        callback?.invoke(rawRes)
                    } else {
                        addLog("ERROR", "GetMessage error ($effectiveChatId, $shiftedId/$rawId): $errorMsg")
                        onComplete()
                    }
                }
            } else {
                addLog("ERROR", "GetMessage error ($effectiveChatId, $shiftedId): $errorMsg")
                onComplete()
            }
        }

        c.send(TdApi.GetMessage(effectiveChatId, shiftedId)) { result ->
            when (result) {
                is TdApi.Message -> {
                    addLog("SUCCESS", "Resolved Telegram message: $effectiveChatId / $shiftedId")
                    callback?.invoke(result)
                }
                is TdApi.Error -> {
                    val isChannelInvalid = result.message.contains("CHANNEL_INVALID", ignoreCase = true)
                    val isChatNotFound = result.message.contains("Chat not found", ignoreCase = true)
                    if (isChannelInvalid) {
                        invalidateResolvedChat(effectiveChatId)
                        val knownUsername = getRegisteredChannelUsername(effectiveChatId)
                        if (!knownUsername.isNullOrEmpty()) {
                            addLog("INFO", "CHANNEL_INVALID for chat $effectiveChatId. Re-resolving public chat @$knownUsername...")
                            searchPublicChat(knownUsername, forceRefresh = true) { chat ->
                                if (chat != null) {
                                    c.send(TdApi.GetMessage(chat.id, shiftedId)) { retryResult ->
                                        if (retryResult is TdApi.Message) {
                                            addLog("SUCCESS", "Resolved Telegram message after username sync: ${chat.id} / $shiftedId")
                                            callback?.invoke(retryResult)
                                        } else if (shiftedId != rawId) {
                                            c.send(TdApi.GetMessage(chat.id, rawId)) { rawRetry ->
                                                if (rawRetry is TdApi.Message) {
                                                    addLog("SUCCESS", "Resolved Telegram message after username sync (raw ID): ${chat.id} / $rawId")
                                                    callback?.invoke(rawRetry)
                                                } else {
                                                    callback?.invoke(null)
                                                }
                                            }
                                        } else {
                                            callback?.invoke(null)
                                        }
                                    }
                                } else {
                                    addLog("ERROR", "Failed to resolve public chat @$knownUsername on CHANNEL_INVALID")
                                    callback?.invoke(null)
                                }
                            }
                        } else {
                            Log.e(TAG, "GetMessage CHANNEL_INVALID for $effectiveChatId without known username")
                            addLog("ERROR", "GetMessage error ($effectiveChatId, $shiftedId): ${result.message}")
                            callback?.invoke(null)
                        }
                    } else if (isChatNotFound) {
                        val knownUsername = getRegisteredChannelUsername(effectiveChatId)
                        if (!knownUsername.isNullOrEmpty()) {
                            searchPublicChat(knownUsername, forceRefresh = false) { pubChat ->
                                if (pubChat != null) {
                                    c.send(TdApi.GetMessage(pubChat.id, shiftedId)) { retryResult ->
                                        if (retryResult is TdApi.Message) {
                                            addLog("SUCCESS", "Resolved Telegram message after username sync: ${pubChat.id} / $shiftedId")
                                            callback?.invoke(retryResult)
                                        } else if (shiftedId != rawId) {
                                            c.send(TdApi.GetMessage(pubChat.id, rawId)) { rawRetry ->
                                                if (rawRetry is TdApi.Message) {
                                                    addLog("SUCCESS", "Resolved Telegram message after username sync (raw ID): ${pubChat.id} / $rawId")
                                                    callback?.invoke(rawRetry)
                                                } else {
                                                    callback?.invoke(null)
                                                }
                                            }
                                        } else {
                                            callback?.invoke(null)
                                        }
                                    }
                                } else {
                                    callback?.invoke(null)
                                }
                            }
                        } else {
                            addLog("INFO", "Chat $effectiveChatId not found ($effectiveChatId, $shiftedId): ${result.message}. Ensuring chat is loaded...")
                            ensureChat(effectiveChatId, forceRefresh = true) { loaded ->
                                if (loaded) {
                                    c.send(TdApi.GetMessage(effectiveChatId, shiftedId)) { retryResult ->
                                        if (retryResult is TdApi.Message) {
                                            addLog("SUCCESS", "Resolved Telegram message after chat sync: $effectiveChatId / $shiftedId")
                                            callback?.invoke(retryResult)
                                        } else if (shiftedId != rawId) {
                                            c.send(TdApi.GetMessage(effectiveChatId, rawId)) { rawRetry ->
                                                if (rawRetry is TdApi.Message) {
                                                    addLog("SUCCESS", "Resolved Telegram message after chat sync (raw ID): $effectiveChatId / $rawId")
                                                    callback?.invoke(rawRetry)
                                                } else {
                                                    callback?.invoke(null)
                                                }
                                            }
                                        } else {
                                            callback?.invoke(null)
                                        }
                                    }
                                } else {
                                    tryRawIdFallbackOrError(result.message) { callback?.invoke(null) }
                                }
                            }
                        }
                    } else {
                        // Not chat-not-found; e.g. message not found with shiftedId
                        tryRawIdFallbackOrError(result.message) { callback?.invoke(null) }
                    }
                }
                else -> callback?.invoke(null)
            }
        }
    }

    /**
     * Applies peak performance MTProto settings for high-speed file transfers and live streaming.
     * Modeled after Nagram and CherryGram download acceleration tricks:
     * 1. SetNetworkType(WiFi) removes cellular throttling and unlocks maximum chunk sizes.
     * 2. use_pfs = false removes Diffie-Hellman PFS re-handshake latency.
     * 3. use_quick_ack = true speeds up chunk ACKs.
     * 4. use_storage_optimizer = true avoids cache thrashing.
     * 5. ignore_background_updates = true dedicates TCP streams to media downloading.
     * 6. disable_persistent_network_statistics = true stops disk write overhead per chunk.
     * 7. prefer_ipv6 = false avoids mobile carrier IPv6 routing bottlenecks.
     * 8. storage_max_files_size & storage_immunity_delay prevent eviction of downloading parts.
     */
    fun getAppropriateNetworkType(): TdApi.NetworkType {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val activeNet = cm?.activeNetwork
            val caps = cm?.getNetworkCapabilities(activeNet)
            when {
                caps == null -> TdApi.NetworkTypeOther()
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TdApi.NetworkTypeWiFi()
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> {
                    val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
                    if (tm?.isNetworkRoaming == true) {
                        TdApi.NetworkTypeMobileRoaming()
                    } else {
                        TdApi.NetworkTypeMobile()
                    }
                }
                else -> TdApi.NetworkTypeOther()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to determine network type: ${e.message}")
            TdApi.NetworkTypeOther()
        }
    }

    fun optimizeNetworkForDownload(force: Boolean = false) {
        val c = client ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastNetworkOptimizeMs < 15_000L) return
        lastNetworkOptimizeMs = now

        // Force WiFi network classification so cellular connections do not throttle chunk sizes/queues.
        c.send(TdApi.SetNetworkType(TdApi.NetworkTypeWiFi()), null)
        c.send(TdApi.SetOption("use_pfs", TdApi.OptionValueBoolean(false)), null)
        c.send(TdApi.SetOption("use_quick_ack", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("use_storage_optimizer", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("ignore_background_updates", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("is_network_online", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("disable_persistent_network_statistics", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("disable_network_statistics", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("prefer_ipv6", TdApi.OptionValueBoolean(false)), null)
        c.send(TdApi.SetOption("storage_max_files_size", TdApi.OptionValueInteger(50L * 1024 * 1024 * 1024L)), null)
        c.send(TdApi.SetOption("storage_max_file_count", TdApi.OptionValueInteger(100000L)), null)
        c.send(TdApi.SetOption("storage_immunity_delay", TdApi.OptionValueInteger(86400L)), null)
        c.send(TdApi.SetOption("reuse_uploaded_photos_by_hash", TdApi.OptionValueBoolean(true)), null)
    }

    fun keepAliveForBackgroundDownload() {
        val c = client ?: return
        c.send(TdApi.SetOption("online", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("is_network_online", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetOption("ignore_background_updates", TdApi.OptionValueBoolean(true)), null)
        c.send(TdApi.SetNetworkType(TdApi.NetworkTypeWiFi()), null)
    }

    fun downloadFile(fileId: Int, offset: Long = 0, limit: Long = 0, priority: Int = 32) {
        if (priority > 1) {
            addLog("INFO", "Requesting MTProto chunk download: fileId=$fileId, offset=$offset, limit=$limit, priority=$priority")
        }
        client?.send(TdApi.DownloadFile(fileId, priority, offset, limit, false)) { result ->
            if (result is TdApi.Error) {
                Log.e(TAG, "DownloadFile error ($fileId): ${result.code} - ${result.message}")
                if (priority > 1) {
                    addLog("ERROR", "DownloadFile error ($fileId): ${result.code} - ${result.message}")
                    MediaDiagnosticsTracker.updateTdlibStreamStatus("DownloadFile Error ${result.code}: ${result.message}")
                }
                fileErrorListeners[fileId]?.forEach { listener ->
                    runCatching { listener(result.code, result.message) }
                }
            }
        }
    }

    fun addFileToDownloads(fileId: Int, chatId: Long = 0L, messageId: Long = 0L, priority: Int = 32) {
        if (chatId == 0L || messageId == 0L) return
        val isAlreadyShifted = (messageId >= 1_048_576L) && ((messageId and 0xFFFFFL) == 0L)
        val shiftedId = if (isAlreadyShifted) messageId else (messageId shl 20)
        val absId = kotlin.math.abs(chatId)
        val bareId = if (absId > 1000000000000L) absId - 1000000000000L else absId
        val isSupergroup = (absId > 1000000000000L) || (getRegisteredChannelUsername(chatId) != null)
        val effectiveChatId = if (isSupergroup && chatId > 0) {
            -(1000000000000L + bareId)
        } else {
            chatId
        }
        client?.send(TdApi.AddFileToDownloads(fileId, effectiveChatId, shiftedId, priority)) { result ->
            if (result is TdApi.Error) {
                Log.w(TAG, "AddFileToDownloads error ($fileId): ${result.message}")
            } else {
                Log.i(TAG, "AddFileToDownloads registered fileId=$fileId in TDLib background download manager")
            }
        }
    }

    fun toggleDownloadIsPaused(fileId: Int, isPaused: Boolean) {
        if (isPaused) {
            client?.send(TdApi.CancelDownloadFile(fileId, false), null)
        }
        client?.send(TdApi.ToggleDownloadIsPaused(fileId, isPaused)) { result ->
            if (result is TdApi.Error) {
                Log.w(TAG, "ToggleDownloadIsPaused error ($fileId, isPaused=$isPaused): ${result.message}")
            } else {
                Log.i(TAG, "ToggleDownloadIsPaused success ($fileId, isPaused=$isPaused)")
            }
        }
    }

    fun getFile(fileId: Int, callback: ((TdApi.File?) -> Unit)? = null) {
        val c = client
        if (c == null || _authState.value != AuthState.Ready) {
            callback?.invoke(null)
            return
        }
        c.send(TdApi.GetFile(fileId)) { result ->
            if (result is TdApi.File) {
                cachedFiles[result.id] = result
                callback?.invoke(result)
            } else {
                callback?.invoke(null)
            }
        }
    }

    fun getFileDownloadedPrefixSize(fileId: Int, offset: Long, callback: (Long) -> Unit) {
        val c = client
        if (c == null || _authState.value != AuthState.Ready || offset < 0L) {
            callback(0L)
            return
        }
        c.send(TdApi.GetFileDownloadedPrefixSize(fileId, offset)) { result ->
            val prefixSize = (result as? TdApi.FileDownloadedPrefixSize)?.size ?: 0L
            callback(prefixSize.coerceAtLeast(0L))
        }
    }

    private val pendingStreamingCancelJobs = ConcurrentHashMap<Int, Job>()

    fun acquireStreamingLease(fileId: Int): Int {
        keepStreamingDownload(fileId)
        val count = activeStreamingLeases.computeIfAbsent(fileId) { AtomicInteger(0) }.incrementAndGet()
        if (count == 1) {
            optimizeNetworkForDownload()
        }
        publishSessionDiagnostics()
        return count
    }

    fun releaseStreamingLease(fileId: Int, delayMs: Long = 3500L) {
        val remaining = activeStreamingLeases[fileId]?.updateAndGet { cur ->
            if (cur > 0) cur - 1 else 0
        } ?: 0
        if (remaining == 0 && !isExplicitFullDownload(fileId)) {
            cancelStreamingDownload(fileId, delayMs)
        }
        publishSessionDiagnostics()
    }

    fun cancelStreamingDownload(fileId: Int, delayMs: Long = 3500L) {
        if (isExplicitFullDownload(fileId)) return
        if ((activeStreamingLeases[fileId]?.get() ?: 0) > 0) return
        val job = scope.launch {
            delay(delayMs)
            pendingStreamingCancelJobs.remove(fileId)
            if ((activeStreamingLeases[fileId]?.get() ?: 0) > 0 || isExplicitFullDownload(fileId)) {
                return@launch
            }
            addLog("INFO", "Cancelled streaming download for fileId=$fileId")
            client?.send(TdApi.CancelDownloadFile(fileId, false), null)
        }
        val prev = pendingStreamingCancelJobs.put(fileId, job)
        prev?.cancel()
    }

    fun keepStreamingDownload(fileId: Int) {
        val prev = pendingStreamingCancelJobs.remove(fileId)
        prev?.cancel()
    }

    fun cancelDownload(fileId: Int) {
        keepStreamingDownload(fileId)
        if (isExplicitFullDownload(fileId) || pendingStreamingCancelJobs.containsKey(fileId)) {
            addLog("INFO", "Cancelled download for fileId=$fileId")
        }
        client?.send(TdApi.RemoveFileFromDownloads(fileId, false), null)
        client?.send(TdApi.CancelDownloadFile(fileId, false), null)
    }

    /**
     * Executes a TDLib query asynchronously and suspends until a result is received.
     * Returns null if TDLib is not ready within the timeout or if the query fails.
     */
    suspend fun <T : TdApi.Object> sendQuery(query: TdApi.Function<T>, timeoutMs: Long = 15_000L): TdApi.Object? = withTimeoutOrNull(timeoutMs) {
        if (!awaitReady(4000L)) return@withTimeoutOrNull null
        val c = client ?: return@withTimeoutOrNull null
        suspendCancellableCoroutine { cont ->
            c.send(query) { result ->
                if (cont.isActive) cont.resume(result)
            }
        }
    }

    /**
     * Sends a raw TDLib query with an optional result handler callback.
     */
    fun sendRaw(query: TdApi.Function<*>, handler: ((TdApi.Object) -> Unit)? = null) {
        val c = client
        if (c == null) {
            handler?.invoke(TdApi.Error(500, "TDLib client not initialized"))
            return
        }
        c.send(query) { result ->
            handler?.invoke(result)
        }
    }

    fun isReady(): Boolean = _authState.value == AuthState.Ready

    @Synchronized
    fun shutdown() {
        val prevClient = client
        val latch = if (prevClient != null) CountDownLatch(1) else null
        pendingCloseLatch = latch
        clientGeneration.incrementAndGet()
        try {
            pendingStreamingCancelJobs.values.forEach { it.cancel() }
            pendingStreamingCancelJobs.clear()
            addLog("INFO", "Shutting down TDLib client")
            prevClient?.send(TdApi.Close(), null)
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TDLib", e)
        }
        client = null
        if (latch != null) {
            runCatching { latch.await(3000L, TimeUnit.MILLISECONDS) }
            pendingCloseLatch = null
        }
        lastNetworkOptimizeMs = 0L
        activeStreamingLeases.clear()
        fileErrorListeners.clear()
        remoteFileIdCache.clear()
        cachedFiles.clear()
        TdlibRandomAccessStream.clearSessionCoordinators(currentSessionId)
        updateAuthState(AuthState.Idle)
        channelUsernames.clear()
        failedChats.clear()
        resolvedPublicChats.clear()
        resolvedChatsById.clear()
        failedPublicChatSearches.clear()
        synchronized(inFlightPublicChatSearches) {
            inFlightPublicChatSearches.clear()
        }
        publishSessionDiagnostics()
    }
}
