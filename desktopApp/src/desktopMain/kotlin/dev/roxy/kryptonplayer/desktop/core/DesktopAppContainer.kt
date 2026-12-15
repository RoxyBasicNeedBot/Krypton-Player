package dev.roxy.kryptonplayer.desktop.core

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Central dependency container and lifecycle coordinator for Krypton Player Desktop (`:desktopApp`).
 */
class DesktopAppContainer {

    val paths: DesktopPaths = DesktopPaths

    val diagnostics: DesktopDiagnostics = DesktopDiagnostics(
        logsDir = paths.logsDir,
    )

    val preferencesStore: DesktopPreferencesStore = DesktopPreferencesStore(
        datastoreDir = paths.datastoreDir,
        diagnostics = diagnostics,
    )

    val network: DesktopNetwork = DesktopNetwork(
        preferencesStore = preferencesStore,
        diagnostics = diagnostics,
    )

    val tdlibController: DesktopTdlibController = DesktopTdlibController(
        tdlibRootDir = paths.tdlibDir,
        appDiagnostics = diagnostics,
    )

    val streamingProxy: DesktopStreamingProxy = DesktopStreamingProxy(
        tdlibController = tdlibController,
        preferencesStore = preferencesStore,
        okHttpClient = network.okHttpClient,
        diagnostics = diagnostics,
    )

    val mpvEngine: DesktopMpvEngine = DesktopMpvEngine(
        preferencesStore = preferencesStore,
        streamingProxy = streamingProxy,
        diagnostics = diagnostics,
    )

    val mediaScanner: DesktopMediaScanner = DesktopMediaScanner(
        preferencesStore = preferencesStore,
        diagnostics = diagnostics,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initialized = AtomicBoolean(false)
    private val shutDown = AtomicBoolean(false)

    @Synchronized
    fun initialize() {
        if (!initialized.compareAndSet(false, true)) return
        shutDown.set(false)

        paths.ensureDirectories()
        paths.ensureBundledShadersInstalled()
        paths.getOrCreateDeviceId()

        runCatching { streamingProxy.ensureStarted() }
            .onFailure { err ->
                diagnostics.log("PROXY", "ERROR", "Failed to start local streaming proxy: ${err.message}")
            }

        scope.launch {
            val playerPrefs = preferencesStore.playerPreferences.value
            val hasBotCreds = playerPrefs.telegramBotToken.isNotBlank() &&
                playerPrefs.telegramApiId != 0 &&
                playerPrefs.telegramApiHash.isNotBlank()
            if (hasBotCreds) {
                tdlibController.initialize(
                    botToken = playerPrefs.telegramBotToken,
                    apiId = playerPrefs.telegramApiId,
                    apiHash = playerPrefs.telegramApiHash,
                )
            } else {
                tdlibController.initializeFromCachedSession()
            }
        }

        scope.launch {
            mpvEngine.initialize()
        }

        mediaScanner.refreshAsync()
        diagnostics.log("APP", "INFO", "DesktopAppContainer initialized (root=${paths.rootDir.absolutePath})")
    }

    fun buildAdvancedDumpReport(): String = diagnostics.buildAdvancedDumpReport(
        playbackState = mpvEngine.snapshot.value,
        tdlibStats = tdlibController.diagnostics.value,
    )

    @Synchronized
    fun shutdown() {
        if (!shutDown.compareAndSet(false, true)) return
        initialized.set(false)

        runCatching { mpvEngine.shutdown() }
        runCatching { streamingProxy.shutdown() }
        runCatching { tdlibController.shutdown() }
        runCatching { network.syncClient.disconnect() }
        runCatching {
            network.okHttpClient.dispatcher.executorService.shutdown()
            network.okHttpClient.connectionPool.evictAll()
        }
        scope.cancel()
        diagnostics.log("APP", "INFO", "DesktopAppContainer shut down")
    }

    companion object {
        val shared: DesktopAppContainer by lazy { DesktopAppContainer() }
    }
}
