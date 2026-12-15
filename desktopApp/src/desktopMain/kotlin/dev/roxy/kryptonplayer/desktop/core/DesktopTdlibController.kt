package dev.roxy.kryptonplayer.desktop.core

import dev.roxy.kryptonplayer.desktop.DesktopBuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

data class TdlibDiagnosticsSnapshot(
    val status: String = "Idle",
    val nativeLoaded: Boolean = false,
    val nativeDllPath: String? = null,
    val isReady: Boolean = false,
    val sessionId: String = "none",
    val sessionMode: String = "Not Initialized",
    val credentialsConfigured: Boolean = false,
    val cachedFilesCount: Int = 0,
    val resolvedChatsCount: Int = 0,
    val activeLeasesCount: Int = 0,
    val activeFileName: String = "",
    val activeFileTotalBytes: Long = 0L,
    val activeFileDownloadedBytes: Long = 0L,
    val streamingStatus: String = "Idle",
    val lastError: String = "",
)

@Serializable
private data class PersistedTdlibSessionState(
    val lastBotToken: String = "",
    val lastApiId: Int = 0,
    val lastApiHash: String = "",
    val lastSessionId: String = "none",
    val readySessions: Set<String> = emptySet(),
    val lastChatsSyncBySession: Map<String, Long> = emptyMap(),
    val channelUsernamesBySession: Map<String, Map<String, String>> = emptyMap(),
)

/**
 * Windows Desktop TDLib MTProto controller wrapping `org.drinkless.tdlib.Client` & `TdApi`.
 *
 * Gracefully enters `Fallback / Native DLL Missing` mode if `tdjni.dll` or OpenSSL/zlib
 * dependencies are absent so HTTP Worker streaming and the rest of the app keep working.
 */
class DesktopTdlibController(
    private val tdlibRootDir: File = DesktopPaths.tdlibDir,
    private val appDiagnostics: DesktopDiagnostics,
) {
    sealed class AuthState {
        data object Idle : AuthState()
        data object Initializing : AuthState()
        data object Ready : AuthState()
        data class NativeMissing(val reason: String) : AuthState()
        data class Error(val message: String) : AuthState()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sessionStateFile = File(tdlibRootDir, "session_meta.json")
    private val sessionJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }
    private val sessionMetaLock = Any()

    @Volatile
    private var persistedMeta: PersistedTdlibSessionState = readSessionMeta()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _diagnostics = MutableStateFlow(TdlibDiagnosticsSnapshot())
    val diagnostics: StateFlow<TdlibDiagnosticsSnapshot> = _diagnostics.asStateFlow()
    val diagnosticsState: StateFlow<TdlibDiagnosticsSnapshot>
        get() = diagnostics

    private val clientGeneration = AtomicLong(0L)

    @Volatile
    private var client: Client? = null

    @Volatile
    private var pendingCloseLatch: CountDownLatch? = null

    @Volatile
    private var nativeLoadAttempted = false

    @Volatile
    private var nativeLoaded = false

    @Volatile
    private var nativeDllPath: String? = null

    @Volatile
    private var lastBotToken: String = ""

    @Volatile
    private var lastApiId: Int = 0

    @Volatile
    private var lastApiHash: String = ""

    @Volatile
    private var currentSessionId: String = "none"

    @Volatile
    private var sessionModeDescription: String = "Not Initialized"

    @Volatile
    private var sawWaitPhoneNumber = false

    @Volatile
    private var sessionWasPreviouslyReady = false

    @Volatile
    private var lastNetworkOptimizeMs = 0L

    @Volatile
    private var lastErrorMessage = ""

    @Volatile
    private var streamingStatus = "Idle"

    @Volatile
    private var activeFileName = ""

    @Volatile
    private var activeFileTotalBytes = 0L

    @Volatile
    private var activeFileDownloadedBytes = 0L

    private val cachedFiles = ConcurrentHashMap<Int, TdApi.File>()
    private val remoteFileIdCache = ConcurrentHashMap<String, Int>()
    private val explicitFullDownloads = ConcurrentHashMap.newKeySet<Int>()
    private val activeStreamingLeases = ConcurrentHashMap<Int, AtomicInteger>()
    private val fileListeners = ConcurrentHashMap<Int, CopyOnWriteArrayList<(TdApi.File) -> Unit>>()
    private val fileErrorListeners = ConcurrentHashMap<Int, CopyOnWriteArrayList<(Int, String) -> Unit>>()
    private val pendingStreamingCancelJobs = ConcurrentHashMap<Int, Job>()

    private val channelUsernames = ConcurrentHashMap<Long, String>()
    private val resolvedPublicChats = ConcurrentHashMap<String, TdApi.Chat>()
    private val resolvedChatsById = ConcurrentHashMap<Long, TdApi.Chat>()
    private val failedPublicChatSearches = ConcurrentHashMap<String, Long>()
    private val inFlightPublicChatSearches = ConcurrentHashMap<String, CopyOnWriteArrayList<(TdApi.Chat?) -> Unit>>()
    private val failedChats = ConcurrentHashMap<Long, Long>()

    @Synchronized
    fun ensureNativeLoaded(): Boolean {
        if (nativeLoadAttempted) return nativeLoaded
        nativeLoadAttempted = true

        val dependencyOrder = listOf(
            "zlib1.dll",
            "libcrypto-3-x64.dll",
            "libssl-3-x64.dll",
        )

        val bundledDir = DesktopPaths.resolveBundledNativeDir()
        for (depName in dependencyOrder) {
            val depFile = bundledDir?.let { File(it, depName) }?.takeIf { it.isFile }
                ?: DesktopPaths.findNativeLibraryFile(depName)
            if (depFile != null) {
                runCatching { System.load(depFile.absolutePath) }
                    .onFailure { err ->
                        appDiagnostics.log("TDLIB", "WARN", "Optional preload warning for $depName: ${err.message}")
                    }
            }
        }

        val tdjniFile = bundledDir?.let { File(it, "tdjni.dll") }?.takeIf { it.isFile }
            ?: DesktopPaths.findNativeLibraryFile("tdjni.dll", "libtdjni.so", "libtdjni.dylib")

        val loadedFromPath = if (tdjniFile != null) {
            runCatching {
                System.load(tdjniFile.absolutePath)
                nativeDllPath = tdjniFile.absolutePath
                true
            }.onFailure { err ->
                appDiagnostics.log("TDLIB", "WARN", "Failed to load ${tdjniFile.absolutePath}: ${err.message}")
            }.getOrDefault(false)
        } else {
            false
        }

        val loadedFromSystem = if (!loadedFromPath) {
            runCatching {
                System.loadLibrary("tdjni")
                nativeDllPath = "system:tdjni"
                true
            }.getOrDefault(false)
        } else {
            true
        }

        if (!loadedFromSystem) {
            nativeLoaded = false
            lastErrorMessage = "TDLib native DLL not found; HTTP Worker fallback active"
            _authState.value = AuthState.NativeMissing(lastErrorMessage)
            appDiagnostics.log("TDLIB", "WARN", "Native TDLib DLL missing -> status='Fallback / Native DLL Missing'")
            publishDiagnostics("Fallback / Native DLL Missing")
            return false
        }

        val bridgeReady = runCatching {
            Client.execute(TdApi.SetLogVerbosityLevel(0))
            true
        }.onFailure { err ->
            lastErrorMessage = err.message ?: err.javaClass.simpleName
            appDiagnostics.log("TDLIB", "WARN", "TDLib native execution check failed: $lastErrorMessage")
        }.getOrDefault(false)

        nativeLoaded = bridgeReady
        if (!bridgeReady) {
            _authState.value = AuthState.NativeMissing("TDLib native bridge unavailable")
            publishDiagnostics("Fallback / Native DLL Missing")
        } else {
            appDiagnostics.log("TDLIB", "SUCCESS", "Loaded native TDLib bridge (${nativeDllPath ?: "system"})")
            publishDiagnostics()
        }
        return bridgeReady
    }

    fun isNativeLoaded(): Boolean = nativeLoaded

    fun isReady(): Boolean = _authState.value == AuthState.Ready

    fun getActiveSessionId(): String = currentSessionId

    fun getCachedFile(fileId: Int): TdApi.File? = cachedFiles[fileId]

    fun getCachedRemoteFile(remoteFileId: String): TdApi.File? {
        val normalized = normalizeRemoteFileId(remoteFileId)
        val internalId = remoteFileIdCache[normalized] ?: return null
        return cachedFiles[internalId]?.takeIf {
            (it.local.canBeDownloaded || it.local.isDownloadingCompleted) &&
                (it.size > 0L || it.local.path.isNotEmpty() || it.local.isDownloadingActive)
        }
    }

    fun hasPermanentAuthFailure(): Boolean {
        val state = _authState.value
        if (state is AuthState.NativeMissing) return true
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

    fun initializeFromCachedSession(): Boolean {
        val meta = persistedMeta
        if (meta.lastBotToken.isBlank() || meta.lastApiId == 0 || meta.lastApiHash.isBlank()) {
            if (!nativeLoadAttempted) {
                ensureNativeLoaded()
            }
            return false
        }
        appDiagnostics.log("TDLIB", "INFO", "Bootstrapping TDLib from cached session (${meta.lastSessionId})")
        initialize(meta.lastBotToken, meta.lastApiId, meta.lastApiHash)
        return true
    }

    fun isInitializedFor(botToken: String, apiId: Int, apiHash: String): Boolean {
        val cleanToken = botToken.trim()
        val cleanHash = apiHash.trim()
        if (cleanToken.isBlank() || apiId == 0 || cleanHash.isBlank()) return false
        return (client != null || _authState.value is AuthState.Initializing || _authState.value is AuthState.Ready) &&
            cleanToken == lastBotToken &&
            apiId == lastApiId &&
            cleanHash == lastApiHash
    }

    @Synchronized
    fun initialize(botToken: String, apiId: Int, apiHash: String) {
        val effectiveBotToken = botToken.trim()
        val effectiveApiHash = apiHash.trim()

        if (!ensureNativeLoaded()) {
            lastBotToken = effectiveBotToken
            lastApiId = apiId
            lastApiHash = effectiveApiHash
            publishDiagnostics("Fallback / Native DLL Missing")
            return
        }

        val credentialsChanged = effectiveBotToken != lastBotToken ||
            apiId != lastApiId ||
            effectiveApiHash != lastApiHash

        if (effectiveBotToken.isBlank() || apiId == 0 || effectiveApiHash.isBlank()) {
            lastBotToken = effectiveBotToken
            lastApiId = apiId
            lastApiHash = effectiveApiHash
            lastErrorMessage = "Missing Telegram API credentials"
            _authState.value = AuthState.Error(lastErrorMessage)
            appDiagnostics.log("TDLIB", "WARN", lastErrorMessage)
            publishDiagnostics("Error")
            return
        }

        val nextSessionId = computeSessionId(effectiveBotToken, apiId)

        if (client != null || _authState.value is AuthState.Initializing || _authState.value is AuthState.Ready) {
            if (!credentialsChanged) {
                return
            }
            appDiagnostics.log("TDLIB", "INFO", "Telegram credentials changed ($currentSessionId -> $nextSessionId); restarting session")
            shutdown()
        }

        lastBotToken = effectiveBotToken
        lastApiId = apiId
        lastApiHash = effectiveApiHash
        currentSessionId = nextSessionId
        sawWaitPhoneNumber = false
        sessionWasPreviouslyReady = nextSessionId in persistedMeta.readySessions
        sessionModeDescription = if (sessionWasPreviouslyReady) {
            "Resuming Cached Session"
        } else {
            "Creating New Session"
        }

        updateSessionMeta { meta ->
            meta.copy(
                lastBotToken = effectiveBotToken,
                lastApiId = apiId,
                lastApiHash = effectiveApiHash,
                lastSessionId = nextSessionId,
            )
        }
        restoreCachedUsernames(nextSessionId)

        lastErrorMessage = ""
        _authState.value = AuthState.Initializing
        appDiagnostics.log("TDLIB", "INFO", "Initializing TDLib MTProto client ($nextSessionId, apiId=$apiId)")
        publishDiagnostics("Initializing")

        try {
            val gen = clientGeneration.incrementAndGet()
            client = Client.create(
                { update ->
                    handleUpdate(gen, update, effectiveBotToken, apiId, effectiveApiHash)
                },
                { err ->
                    if (gen == clientGeneration.get()) {
                        lastErrorMessage = "TDLib update error: ${err.message}"
                        _authState.value = AuthState.Error(lastErrorMessage)
                        appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
                        publishDiagnostics("Error")
                    }
                },
                { err ->
                    appDiagnostics.log("TDLIB", "WARN", "TDLib exception: ${err.message}")
                },
            )
        } catch (t: Throwable) {
            lastErrorMessage = "Failed to init TDLib client: ${t.message ?: t.javaClass.simpleName}"
            _authState.value = AuthState.Error(lastErrorMessage)
            appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
            publishDiagnostics("Error")
        }
    }

    @Synchronized
    fun reconnect() {
        if (lastBotToken.isNotBlank() && lastApiId != 0 && lastApiHash.isNotBlank()) {
            appDiagnostics.log("TDLIB", "INFO", "Reconnecting TDLib MTProto session...")
            shutdown()
            initialize(lastBotToken, lastApiId, lastApiHash)
        }
    }

    suspend fun awaitReady(timeoutMs: Long = 15_000L): Boolean {
        if (isReady()) return true
        if (hasPermanentAuthFailure()) return false
        val state = _authState.value
        val hasCreds = lastBotToken.isNotBlank() && lastApiId != 0 && lastApiHash.isNotBlank()
        when {
            hasCreds && state is AuthState.Error -> reconnect()
            hasCreds && state is AuthState.Idle -> initialize(lastBotToken, lastApiId, lastApiHash)
            state is AuthState.Idle -> initializeFromCachedSession()
        }
        withTimeoutOrNull(timeoutMs) {
            authState.filter { it is AuthState.Ready || hasPermanentAuthFailure() }.first()
        }
        return isReady()
    }

    private fun handleUpdate(
        gen: Long,
        update: TdApi.Object,
        botToken: String,
        apiId: Int,
        apiHash: String,
    ) {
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
                fileListeners[file.id]?.forEach { listener ->
                    runCatching { listener(file) }
                }
                if (file.local.isDownloadingCompleted && (file.size > 250_000L || isExplicitFullDownload(file.id))) {
                    appDiagnostics.log("TDLIB", "SUCCESS", "File download completed: id=${file.id}, size=${file.size} bytes")
                }
                publishDiagnostics()
            }
        }
    }

    private fun handleAuthState(
        gen: Long,
        state: TdApi.AuthorizationState,
        botToken: String,
        apiId: Int,
        apiHash: String,
    ) {
        val stateName = state::class.java.simpleName
        appDiagnostics.log("TDLIB", "INFO", "Auth state -> $stateName")

        when (state) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> {
                try {
                    val activeSessionId = currentSessionId.ifBlank { computeSessionId(botToken, apiId) }
                    val sessionDir = resolveSessionDirectory(activeSessionId)
                    val params = TdApi.SetTdlibParameters().apply {
                        databaseDirectory = sessionDir.absolutePath
                        useFileDatabase = true
                        useChatInfoDatabase = true
                        useMessageDatabase = true
                        useSecretChats = false
                        this.apiId = apiId
                        this.apiHash = apiHash
                        systemLanguageCode = "en"
                        deviceModel = "Windows Desktop"
                        systemVersion = System.getProperty("os.version") ?: "10.0"
                        applicationVersion = DesktopBuildConfig.APP_VERSION_NAME
                    }
                    client?.send(params) { result ->
                        if (result is TdApi.Error) {
                            lastErrorMessage = "TDLib parameters error (${result.code}): ${result.message}"
                            _authState.value = AuthState.Error(lastErrorMessage)
                            appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
                            publishDiagnostics("Error")
                        }
                    }
                } catch (t: Throwable) {
                    lastErrorMessage = "TDLib parameters setup failed: ${t.message ?: t.javaClass.simpleName}"
                    _authState.value = AuthState.Error(lastErrorMessage)
                    appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
                    publishDiagnostics("Error")
                }
            }

            is TdApi.AuthorizationStateWaitPhoneNumber -> {
                sawWaitPhoneNumber = true
                client?.send(TdApi.CheckAuthenticationBotToken(botToken)) { result ->
                    if (result is TdApi.Error) {
                        lastErrorMessage = "Bot auth failed (${result.code}): ${result.message}"
                        _authState.value = AuthState.Error(lastErrorMessage)
                        appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
                        publishDiagnostics("Error")
                    } else {
                        appDiagnostics.log("TDLIB", "SUCCESS", "Bot token accepted by Telegram MTProto")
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
                lastErrorMessage = ""
                updateSessionMeta { meta ->
                    meta.copy(readySessions = meta.readySessions + activeSessionId)
                }
                _authState.value = AuthState.Ready
                appDiagnostics.log("TDLIB", "SUCCESS", "TDLib Ready ($sessionModeDescription, $activeSessionId)")
                publishDiagnostics("Ready")

                optimizeNetworkForDownload(force = true)

                val now = System.currentTimeMillis()
                val lastSync = persistedMeta.lastChatsSyncBySession[activeSessionId] ?: 0L
                if (!resumedFromCache || (now - lastSync) > LOAD_CHATS_CACHE_TTL_MS) {
                    client?.send(TdApi.LoadChats(TdApi.ChatListMain(), 100)) { res ->
                        if (res is TdApi.Ok) {
                            updateSessionMeta { meta ->
                                meta.copy(
                                    lastChatsSyncBySession = meta.lastChatsSyncBySession + (activeSessionId to System.currentTimeMillis()),
                                )
                            }
                            appDiagnostics.log("TDLIB", "INFO", "Synced recent Telegram chats into TDLib cache")
                            publishDiagnostics()
                        }
                    }
                }
            }

            is TdApi.AuthorizationStateClosed -> {
                pendingCloseLatch?.countDown()
                if (gen == clientGeneration.get()) {
                    _authState.value = AuthState.Idle
                    client = null
                    publishDiagnostics("Idle")
                }
            }
        }
    }

    suspend fun resolveRemoteFile(remoteFileId: String): TdApi.File? {
        if (!awaitReady()) return null
        val urlSafeClean = normalizeRemoteFileId(remoteFileId)
        if (urlSafeClean.isEmpty()) return null

        getCachedRemoteFile(urlSafeClean)?.let { return it }

        val padded = when (urlSafeClean.length % 4) {
            2 -> "$urlSafeClean=="
            3 -> "$urlSafeClean="
            else -> urlSafeClean
        }

        val attempts = buildList<Pair<String, TdApi.FileType?>> {
            add(urlSafeClean to null)
            if (padded != urlSafeClean) {
                add(padded to null)
            }
            add(urlSafeClean to TdApi.FileTypeVideo())
            add(urlSafeClean to TdApi.FileTypeDocument())
        }

        val c = client ?: return null
        for ((candidateId, fileType) in attempts) {
            val res = withTimeoutOrNull(REMOTE_FILE_TIMEOUT_MS) {
                suspendCancellableCoroutine<TdApi.Object?> { cont ->
                    c.send(TdApi.GetRemoteFile(candidateId, fileType)) { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                }
            }
            if (res is TdApi.File) {
                cachedFiles[res.id] = res
                if (res.local.canBeDownloaded || res.local.isDownloadingCompleted || res.size > 0L) {
                    remoteFileIdCache[urlSafeClean] = res.id
                }
                appDiagnostics.log("TDLIB", "FETCH", "Resolved remote file id=${res.id}, size=${res.size}")
                publishDiagnostics()
                return res
            }
        }
        return null
    }

    suspend fun resolveFileFromMessage(
        chatId: Long,
        messageId: Long,
        channelUsername: String? = null,
        expectedFileSize: Long = 0L,
    ): TdApi.File? {
        if (!awaitReady()) return null

        val resolvedUsername = channelUsername ?: getRegisteredChannelUsername(chatId)
        if (!resolvedUsername.isNullOrBlank()) {
            registerChannelUsername(chatId, resolvedUsername)
            if (getResolvedChat(resolvedUsername) == null && !isChannelResolved(chatId)) {
                searchPublicChatSuspend(resolvedUsername)
            }
        }

        val absId = abs(chatId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val supergroupChatId = -(1_000_000_000_000L + bareId)
        val isKnownChannel = chatId < 0 || absId > 1_000_000_000_000L || !resolvedUsername.isNullOrBlank()
        val canTrySupergroup = isKnownChannel || absId < 5_000_000_000L
        val primaryChatId = if (isKnownChannel) supergroupChatId else chatId
        val fallbackChatId = when {
            primaryChatId == supergroupChatId -> chatId
            canTrySupergroup -> supergroupChatId
            else -> primaryChatId
        }

        ensureChatSuspend(primaryChatId)
        var message = getMessageSuspend(primaryChatId, messageId)
        if (message == null && fallbackChatId != primaryChatId) {
            ensureChatSuspend(fallbackChatId)
            message = getMessageSuspend(fallbackChatId, messageId)
        }
        val file = when (val content = message?.content) {
            is TdApi.MessageVideo -> content.video.video
            is TdApi.MessageDocument -> content.document.document
            is TdApi.MessageAnimation -> content.animation.animation
            is TdApi.MessageAudio -> content.audio.audio
            is TdApi.MessageVideoNote -> content.videoNote.video
            else -> null
        }

        if (file != null) {
            if (file.size <= 0L && expectedFileSize > 0L) {
                file.size = expectedFileSize
            }
            cachedFiles[file.id] = file
            appDiagnostics.log("TDLIB", "FETCH", "Resolved message media: fileId=${file.id}, size=${file.size}")
            publishDiagnostics()
        }
        return file
    }

    fun downloadRange(
        fileId: Int,
        offset: Long = 0L,
        limit: Long = 0L,
        priority: Int = 32,
    ) {
        if (priority > 1) {
            appDiagnostics.log("TDLIB", "STREAM", "DownloadFile id=$fileId offset=$offset limit=$limit priority=$priority")
        }
        client?.send(TdApi.DownloadFile(fileId, priority, offset, limit, false)) { result ->
            if (result is TdApi.Error) {
                if (priority > 1) {
                    lastErrorMessage = "DownloadFile error ${result.code}: ${result.message}"
                    appDiagnostics.log("TDLIB", "ERROR", lastErrorMessage)
                    publishDiagnostics()
                }
                fileErrorListeners[fileId]?.forEach { listener ->
                    runCatching { listener(result.code, result.message) }
                }
            }
        }
    }

    fun addFullDownload(
        fileId: Int,
        chatId: Long = 0L,
        messageId: Long = 0L,
        priority: Int = 32,
    ) {
        explicitFullDownloads.add(fileId)
        keepStreamingDownload(fileId)
        optimizeNetworkForDownload()
        if (chatId != 0L && messageId != 0L) {
            val isAlreadyShifted = (messageId >= 1_048_576L) && ((messageId and 0xFFFFFL) == 0L)
            val shiftedId = if (isAlreadyShifted) messageId else (messageId shl 20)
            val absId = abs(chatId)
            val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
            val isSupergroup = (absId > 1_000_000_000_000L) || (getRegisteredChannelUsername(chatId) != null)
            val effectiveChatId = if (isSupergroup && chatId > 0) -(1_000_000_000_000L + bareId) else chatId
            client?.send(TdApi.AddFileToDownloads(fileId, effectiveChatId, shiftedId, priority), null)
        }
        downloadRange(fileId = fileId, offset = 0L, limit = 0L, priority = priority)
    }

    fun isExplicitFullDownload(fileId: Int): Boolean = explicitFullDownloads.contains(fileId)

    fun cancelDownload(fileId: Int) {
        explicitFullDownloads.remove(fileId)
        keepStreamingDownload(fileId)
        client?.send(TdApi.RemoveFileFromDownloads(fileId, false), null)
        client?.send(TdApi.CancelDownloadFile(fileId, false), null)
    }

    fun getFile(fileId: Int, callback: ((TdApi.File?) -> Unit)? = null) {
        val c = client
        if (c == null || !isReady()) {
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
        if (c == null || !isReady() || offset < 0L) {
            callback(0L)
            return
        }
        c.send(TdApi.GetFileDownloadedPrefixSize(fileId, offset)) { result ->
            val prefixSize = (result as? TdApi.FileDownloadedPrefixSize)?.size ?: 0L
            callback(prefixSize.coerceAtLeast(0L))
        }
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
        publishDiagnostics()
    }

    fun acquireStreamingLease(fileId: Int): Int {
        keepStreamingDownload(fileId)
        val count = activeStreamingLeases.computeIfAbsent(fileId) { AtomicInteger(0) }.incrementAndGet()
        if (count == 1) {
            optimizeNetworkForDownload()
        }
        publishDiagnostics()
        return count
    }

    fun releaseStreamingLease(fileId: Int, delayMs: Long = 3500L) {
        val remaining = activeStreamingLeases[fileId]?.updateAndGet { cur ->
            if (cur > 0) cur - 1 else 0
        } ?: 0
        if (remaining == 0 && !isExplicitFullDownload(fileId)) {
            cancelStreamingDownload(fileId, delayMs)
        }
        publishDiagnostics()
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
            client?.send(TdApi.CancelDownloadFile(fileId, false), null)
        }
        val prev = pendingStreamingCancelJobs.put(fileId, job)
        prev?.cancel()
    }

    fun keepStreamingDownload(fileId: Int) {
        pendingStreamingCancelJobs.remove(fileId)?.cancel()
    }

    fun updateStreamingStats(
        fileName: String,
        totalBytes: Long,
        downloadedBytes: Long,
        status: String,
    ) {
        activeFileName = fileName
        activeFileTotalBytes = totalBytes
        activeFileDownloadedBytes = downloadedBytes
        streamingStatus = "$status ($fileName)"
        publishDiagnostics()
    }

    fun updateStreamingProgress(downloadedBytes: Long, totalBytes: Long) {
        if (activeFileName.isBlank()) return
        val nextTotal = if (totalBytes > 0L) totalBytes else activeFileTotalBytes
        val nextStatus = if (nextTotal > 0L && downloadedBytes >= nextTotal) "Completed" else "Streaming Chunks..."
        activeFileDownloadedBytes = downloadedBytes
        activeFileTotalBytes = nextTotal
        streamingStatus = "$nextStatus ($activeFileName)"
        publishDiagnostics()
    }

    fun clearStreamingStats() {
        activeFileName = ""
        activeFileTotalBytes = 0L
        activeFileDownloadedBytes = 0L
        streamingStatus = "Idle"
        publishDiagnostics()
    }

    fun optimizeNetworkForDownload(force: Boolean = false) {
        val c = client ?: return
        val now = System.currentTimeMillis()
        if (!force && now - lastNetworkOptimizeMs < 15_000L) return
        lastNetworkOptimizeMs = now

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

    fun registerChannelUsername(channelId: Long, username: String, persist: Boolean = true) {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
        if (clean.isEmpty()) return
        val absId = abs(channelId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val fullId = 1_000_000_000_000L + bareId
        channelUsernames[bareId] = clean
        channelUsernames[-bareId] = clean
        channelUsernames[fullId] = clean
        channelUsernames[-fullId] = clean
        channelUsernames[channelId] = clean
        channelUsernames[-channelId] = clean
        if (persist && currentSessionId != "none") {
            val sess = currentSessionId
            scope.launch {
                updateSessionMeta { meta ->
                    val existing = meta.channelUsernamesBySession[sess].orEmpty().toMutableMap()
                    existing[bareId.toString()] = clean
                    meta.copy(channelUsernamesBySession = meta.channelUsernamesBySession + (sess to existing))
                }
            }
        }
        publishDiagnostics()
    }

    fun getRegisteredChannelUsername(channelId: Long): String? {
        channelUsernames[channelId]?.let { return it }
        channelUsernames[-channelId]?.let { return it }
        val absId = abs(channelId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val fullId = 1_000_000_000_000L + bareId
        return channelUsernames[bareId]
            ?: channelUsernames[-bareId]
            ?: channelUsernames[fullId]
            ?: channelUsernames[-fullId]
    }

    fun getResolvedChat(username: String): TdApi.Chat? {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim().lowercase()
        return resolvedPublicChats[clean]
    }

    fun getResolvedChat(channelId: Long): TdApi.Chat? {
        resolvedChatsById[channelId]?.let { return it }
        val absId = abs(channelId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val fullId = 1_000_000_000_000L + bareId
        return resolvedChatsById[bareId]
            ?: resolvedChatsById[-bareId]
            ?: resolvedChatsById[fullId]
            ?: resolvedChatsById[-fullId]
    }

    fun isChannelResolved(channelId: Long): Boolean {
        if (getResolvedChat(channelId) != null) return true
        val u = getRegisteredChannelUsername(channelId)
        return !u.isNullOrEmpty() && getResolvedChat(u) != null
    }

    private suspend fun getMessageSuspend(chatId: Long, messageId: Long): TdApi.Message? =
        withTimeoutOrNull(10_000L) {
            suspendCancellableCoroutine { cont ->
                getMessage(chatId, messageId) { msg ->
                    if (cont.isActive) cont.resume(msg)
                }
            }
        }

    fun getMessage(chatId: Long, messageId: Long, callback: ((TdApi.Message?) -> Unit)? = null) {
        val c = client
        if (c == null || !isReady()) {
            callback?.invoke(null)
            return
        }

        val isAlreadyShifted = (messageId >= 1_048_576L) && ((messageId and 0xFFFFFL) == 0L)
        val shiftedId = if (isAlreadyShifted) messageId else (messageId shl 20)
        val rawId = if (isAlreadyShifted) (messageId shr 20) else messageId

        val absId = abs(chatId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val isSupergroup = (absId > 1_000_000_000_000L) || (getRegisteredChannelUsername(chatId) != null)
        val effectiveChatId = if (isSupergroup && chatId > 0) -(1_000_000_000_000L + bareId) else chatId

        fun tryRawFallback() {
            if (shiftedId != rawId) {
                c.send(TdApi.GetMessage(effectiveChatId, rawId)) { rawRes ->
                    callback?.invoke(rawRes as? TdApi.Message)
                }
            } else {
                callback?.invoke(null)
            }
        }

        c.send(TdApi.GetMessage(effectiveChatId, shiftedId)) { result ->
            when (result) {
                is TdApi.Message -> callback?.invoke(result)
                is TdApi.Error -> {
                    val isChannelInvalid = result.message.contains("CHANNEL_INVALID", ignoreCase = true)
                    val isChatNotFound = result.message.contains("Chat not found", ignoreCase = true)
                    if (isChannelInvalid || isChatNotFound) {
                        if (isChannelInvalid) invalidateResolvedChat(effectiveChatId)
                        val knownUsername = getRegisteredChannelUsername(effectiveChatId)
                        if (!knownUsername.isNullOrBlank()) {
                            searchPublicChat(knownUsername, forceRefresh = isChannelInvalid) { pubChat ->
                                if (pubChat != null) {
                                    c.send(TdApi.GetMessage(pubChat.id, shiftedId)) { retryRes ->
                                        if (retryRes is TdApi.Message) {
                                            callback?.invoke(retryRes)
                                        } else if (shiftedId != rawId) {
                                            c.send(TdApi.GetMessage(pubChat.id, rawId)) { rawRetry ->
                                                callback?.invoke(rawRetry as? TdApi.Message)
                                            }
                                        } else {
                                            callback?.invoke(null)
                                        }
                                    }
                                } else {
                                    tryRawFallback()
                                }
                            }
                        } else if (isChatNotFound) {
                            ensureChat(effectiveChatId, forceRefresh = true) { loaded ->
                                if (loaded) {
                                    c.send(TdApi.GetMessage(effectiveChatId, shiftedId)) { retryRes ->
                                        if (retryRes is TdApi.Message) {
                                            callback?.invoke(retryRes)
                                        } else {
                                            tryRawFallback()
                                        }
                                    }
                                } else {
                                    tryRawFallback()
                                }
                            }
                        } else {
                            tryRawFallback()
                        }
                    } else {
                        tryRawFallback()
                    }
                }
                else -> callback?.invoke(null)
            }
        }
    }

    suspend fun ensureChatSuspend(chatId: Long, forceRefresh: Boolean = false): Boolean =
        withTimeoutOrNull(8_000L) {
            if (!awaitReady(4_000L)) return@withTimeoutOrNull false
            suspendCancellableCoroutine { cont ->
                ensureChat(chatId, forceRefresh) { ok ->
                    if (cont.isActive) cont.resume(ok)
                }
            }
        } ?: false

    fun ensureChat(chatId: Long, forceRefresh: Boolean = false, callback: ((Boolean) -> Unit)? = null) {
        val c = client
        if (c == null || !isReady()) {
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
            invalidateResolvedChat(chatId)
            failedChats.remove(chatId)
        }

        val knownUsername = getRegisteredChannelUsername(chatId)
        if (!knownUsername.isNullOrEmpty()) {
            searchPublicChat(knownUsername, forceRefresh = forceRefresh) { pubChat ->
                if (pubChat != null) {
                    failedChats.remove(chatId)
                    callback?.invoke(true)
                } else {
                    checkChatOrContinue(chatId, callback)
                }
            }
        } else {
            checkChatOrContinue(chatId, callback)
        }
    }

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
        val absId = abs(chatId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val isSupergroup = (absId > 1_000_000_000_000L) || (getRegisteredChannelUsername(chatId) != null)

        when {
            isSupergroup -> {
                c.send(TdApi.CreateSupergroupChat(bareId, false)) { res ->
                    if (res is TdApi.Chat) {
                        cacheResolvedChat(res)
                        failedChats.remove(chatId)
                        callback?.invoke(true)
                    } else {
                        c.send(TdApi.CreateSupergroupChat(bareId, true)) { res2 ->
                            if (res2 is TdApi.Chat) {
                                failedChats.remove(chatId)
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
            }
            chatId > 0 -> {
                c.send(TdApi.CreatePrivateChat(chatId, false)) { res ->
                    if (res is TdApi.Chat) {
                        cacheResolvedChat(res)
                        failedChats.remove(chatId)
                        callback?.invoke(true)
                    } else {
                        failedChats[chatId] = System.currentTimeMillis()
                        callback?.invoke(false)
                    }
                }
            }
            chatId < 0 -> {
                c.send(TdApi.CreateBasicGroupChat(absId, false)) { res ->
                    if (res is TdApi.Chat) {
                        cacheResolvedChat(res)
                        failedChats.remove(chatId)
                        callback?.invoke(true)
                    } else {
                        failedChats[chatId] = System.currentTimeMillis()
                        callback?.invoke(false)
                    }
                }
            }
            else -> callback?.invoke(false)
        }
    }

    suspend fun searchPublicChatSuspend(username: String, forceRefresh: Boolean = false): TdApi.Chat? =
        withTimeoutOrNull(5_000L) {
            val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
            if (clean.isEmpty()) return@withTimeoutOrNull null
            if (!forceRefresh) {
                resolvedPublicChats[clean.lowercase()]?.let { return@withTimeoutOrNull it }
            }
            if (!awaitReady(4_000L)) return@withTimeoutOrNull null
            suspendCancellableCoroutine { cont ->
                searchPublicChat(clean, forceRefresh) { chat ->
                    if (cont.isActive) cont.resume(chat)
                }
            }
        }

    fun searchPublicChat(username: String, forceRefresh: Boolean = false, callback: ((TdApi.Chat?) -> Unit)? = null) {
        val clean = username.removePrefix("@").removePrefix("https://t.me/").trim()
        if (clean.isEmpty()) {
            callback?.invoke(null)
            return
        }
        val key = clean.lowercase()
        if (!forceRefresh) {
            resolvedPublicChats[key]?.let {
                callback?.invoke(it)
                return
            }
            val lastFailed = failedPublicChatSearches[key]
            if (lastFailed != null && System.currentTimeMillis() - lastFailed < 10_000L) {
                callback?.invoke(null)
                return
            }
        } else {
            resolvedPublicChats.remove(key)
            failedPublicChatSearches.remove(key)
        }

        val c = client
        if (c == null || !isReady()) {
            callback?.invoke(null)
            return
        }

        var isFirstCaller = false
        synchronized(inFlightPublicChatSearches) {
            val pending = inFlightPublicChatSearches[key]
            if (pending != null) {
                if (callback != null) pending.add(callback)
                return
            } else {
                val list = CopyOnWriteArrayList<(TdApi.Chat?) -> Unit>()
                if (callback != null) list.add(callback)
                inFlightPublicChatSearches[key] = list
                isFirstCaller = true
            }
        }
        if (!isFirstCaller) return

        c.send(TdApi.SearchPublicChat(clean)) { res ->
            val callbacks = synchronized(inFlightPublicChatSearches) {
                inFlightPublicChatSearches.remove(key)
            }
            if (res is TdApi.Chat) {
                failedPublicChatSearches.remove(key)
                resolvedPublicChats[key] = res
                cacheResolvedChat(res)
                registerChannelUsername(res.id, clean)
                callbacks?.forEach { cb -> runCatching { cb(res) } }
            } else {
                failedPublicChatSearches[key] = System.currentTimeMillis()
                callbacks?.forEach { cb -> runCatching { cb(null) } }
            }
        }
    }

    private fun invalidateResolvedChat(chatId: Long) {
        val absId = abs(chatId)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val fullId = 1_000_000_000_000L + bareId
        resolvedChatsById.remove(chatId)
        resolvedChatsById.remove(-chatId)
        resolvedChatsById.remove(bareId)
        resolvedChatsById.remove(-bareId)
        resolvedChatsById.remove(fullId)
        resolvedChatsById.remove(-fullId)
    }

    private fun cacheResolvedChat(chat: TdApi.Chat) {
        resolvedChatsById[chat.id] = chat
        val absId = abs(chat.id)
        val bareId = if (absId > 1_000_000_000_000L) absId - 1_000_000_000_000L else absId
        val fullId = 1_000_000_000_000L + bareId
        resolvedChatsById[bareId] = chat
        resolvedChatsById[-bareId] = chat
        resolvedChatsById[fullId] = chat
        resolvedChatsById[-fullId] = chat
    }

    private fun normalizeRemoteFileId(remoteFileId: String): String =
        remoteFileId.trim().replace(' ', '-').replace('+', '-').replace('/', '_').trimEnd('=')

    private fun computeSessionId(botToken: String, apiId: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$apiId:${botToken.trim()}".toByteArray(Charsets.UTF_8))
        val hex = digest.take(8).joinToString("") { "%02x".format(it) }
        return "session_$hex"
    }

    private fun resolveSessionDirectory(sessionId: String): File {
        tdlibRootDir.mkdirs()
        return File(tdlibRootDir, sessionId).apply { mkdirs() }
    }

    private fun restoreCachedUsernames(sessionId: String) {
        val map = persistedMeta.channelUsernamesBySession[sessionId].orEmpty()
        for ((idStr, username) in map) {
            val chatId = idStr.toLongOrNull() ?: continue
            if (username.isNotBlank()) {
                registerChannelUsername(chatId, username, persist = false)
            }
        }
    }

    private fun readSessionMeta(): PersistedTdlibSessionState {
        if (!sessionStateFile.isFile) return PersistedTdlibSessionState()
        return runCatching {
            val text = sessionStateFile.readText(Charsets.UTF_8)
            if (text.isBlank()) PersistedTdlibSessionState() else sessionJson.decodeFromString(PersistedTdlibSessionState.serializer(), text)
        }.getOrDefault(PersistedTdlibSessionState())
    }

    private fun updateSessionMeta(transform: (PersistedTdlibSessionState) -> PersistedTdlibSessionState) {
        synchronized(sessionMetaLock) {
            val updated = transform(persistedMeta)
            persistedMeta = updated
            runCatching {
                tdlibRootDir.mkdirs()
                val text = sessionJson.encodeToString(PersistedTdlibSessionState.serializer(), updated)
                DesktopPaths.writeTextAtomically(sessionStateFile, text)
            }
        }
    }

    private fun publishDiagnostics(overrideStatus: String? = null) {
        val status = overrideStatus ?: when (val s = _authState.value) {
            is AuthState.Idle -> if (!nativeLoaded && nativeLoadAttempted) "Fallback / Native DLL Missing" else "Idle"
            is AuthState.Initializing -> "Initializing"
            is AuthState.Ready -> "Ready"
            is AuthState.NativeMissing -> "Fallback / Native DLL Missing"
            is AuthState.Error -> "Error: ${s.message}"
        }
        val credsOk = lastBotToken.isNotBlank() && lastApiId != 0 && lastApiHash.isNotBlank()
        _diagnostics.value = TdlibDiagnosticsSnapshot(
            status = status,
            nativeLoaded = nativeLoaded,
            nativeDllPath = nativeDllPath,
            isReady = isReady(),
            sessionId = currentSessionId,
            sessionMode = sessionModeDescription,
            credentialsConfigured = credsOk,
            cachedFilesCount = cachedFiles.size,
            resolvedChatsCount = resolvedPublicChats.size + channelUsernames.size,
            activeLeasesCount = activeStreamingLeases.values.count { it.get() > 0 },
            activeFileName = activeFileName,
            activeFileTotalBytes = activeFileTotalBytes,
            activeFileDownloadedBytes = activeFileDownloadedBytes,
            streamingStatus = streamingStatus,
            lastError = lastErrorMessage,
        )
    }

    @Synchronized
    fun shutdown() {
        val prevClient = client
        val latch = if (prevClient != null) CountDownLatch(1) else null
        pendingCloseLatch = latch
        clientGeneration.incrementAndGet()
        pendingStreamingCancelJobs.values.forEach { it.cancel() }
        pendingStreamingCancelJobs.clear()
        runCatching { prevClient?.send(TdApi.Close(), null) }
        client = null
        if (latch != null) {
            runCatching { latch.await(3_000L, TimeUnit.MILLISECONDS) }
            pendingCloseLatch = null
        }
        lastNetworkOptimizeMs = 0L
        activeStreamingLeases.clear()
        fileListeners.clear()
        fileErrorListeners.clear()
        remoteFileIdCache.clear()
        cachedFiles.clear()
        channelUsernames.clear()
        failedChats.clear()
        resolvedPublicChats.clear()
        resolvedChatsById.clear()
        failedPublicChatSearches.clear()
        synchronized(inFlightPublicChatSearches) {
            inFlightPublicChatSearches.clear()
        }
        _authState.value = if (!nativeLoaded && nativeLoadAttempted) {
            AuthState.NativeMissing(lastErrorMessage.ifBlank { "Native TDLib DLL missing" })
        } else {
            AuthState.Idle
        }
        clearStreamingStats()
        publishDiagnostics()
    }

    private companion object {
        const val REMOTE_FILE_TIMEOUT_MS = 18_000L
        const val LOAD_CHATS_CACHE_TTL_MS = 6L * 60L * 60L * 1000L
    }
}
