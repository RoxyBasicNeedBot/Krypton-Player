package dev.roxy.kryptonplayer.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import dev.roxy.kryptonplayer.desktop.core.DesktopAppContainer
import dev.roxy.kryptonplayer.desktop.core.DesktopMediaItem
import dev.roxy.kryptonplayer.desktop.resources.Res
import dev.roxy.kryptonplayer.desktop.resources.logo
import dev.roxy.kryptonplayer.desktop.ui.DesktopKeyboardInputGuard
import dev.roxy.kryptonplayer.desktop.ui.DesktopMainShell
import dev.roxy.kryptonplayer.desktop.ui.DesktopShellController
import dev.roxy.kryptonplayer.desktop.ui.prettyMediaTitle
import java.awt.Dimension
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource

fun main(args: Array<String>) {
    val container = DesktopAppContainer.shared
    container.initialize()

    SingletonImageLoader.setSafe { context ->
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { container.network.okHttpClient }))
            }
            .crossfade(true)
            .build()
    }

    val argPaths = args.filter { !it.startsWith("-") && it.isNotBlank() }
    val startupDrop = if (argPaths.isNotEmpty()) {
        container.mediaScanner.resolveDroppedPaths(argPaths)
    } else {
        null
    }

    val openPlayerAtLaunch = startupDrop?.videos?.isNotEmpty() == true
    if (startupDrop != null && startupDrop.videos.isNotEmpty()) {
        val extraDroppedSubs = startupDrop.subtitles.map { it.absolutePath }
        val items = startupDrop.videos.mapIndexed { idx, video ->
            val companionSubs = container.mediaScanner.findCompanionSubtitles(File(video.path))
                .map { it.absolutePath }
            val mergedSubs = if (idx == 0) (companionSubs + extraDroppedSubs).distinct() else companionSubs
            DesktopMediaItem(
                mediaId = video.uriString,
                uri = video.uriString,
                title = prettyMediaTitle(video.displayName),
                durationMs = video.duration,
                externalSubtitles = mergedSubs,
            )
        }
        container.mpvEngine.setPlaylist(items, startIndex = 0, playWhenReady = true)
    }

    application {
        val windowState = rememberWindowState(width = 1280.dp, height = 820.dp)
        val shellController = remember { DesktopShellController(initialOpenPlayer = openPlayerAtLaunch) }
        val keyboardGuard = remember { DesktopKeyboardInputGuard() }
        val scope = rememberCoroutineScope()

        fun handleClose() {
            container.shutdown()
            exitApplication()
        }

        Window(
            onCloseRequest = ::handleClose,
            undecorated = true,
            state = windowState,
            title = "Krypton Player ${DesktopBuildConfig.APP_VERSION_NAME}",
            icon = painterResource(Res.drawable.logo),
            onPreviewKeyEvent = { event ->
                shellController.handleKeyEvent(
                    event = event,
                    container = container,
                    windowState = windowState,
                    keyboardGuard = keyboardGuard,
                )
            },
        ) {
            DisposableEffect(window) {
                window.minimumSize = Dimension(960, 640)
                val previousTarget = window.dropTarget
                val dropTarget = DropTarget(
                    window,
                    DnDConstants.ACTION_COPY,
                    object : DropTargetAdapter() {
                        override fun dragEnter(dtde: DropTargetDragEvent) {
                            if (dtde.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ||
                                dtde.isDataFlavorSupported(DataFlavor.stringFlavor)
                            ) {
                                dtde.acceptDrag(DnDConstants.ACTION_COPY)
                                scope.launch { shellController.isDragHovering = true }
                            } else {
                                dtde.rejectDrag()
                            }
                        }

                        override fun dragExit(dte: DropTargetEvent) {
                            scope.launch { shellController.isDragHovering = false }
                        }

                        @Suppress("UNCHECKED_CAST")
                        override fun drop(dtde: DropTargetDropEvent) {
                            scope.launch { shellController.isDragHovering = false }
                            val transferable = dtde.transferable
                            val rawPaths = when {
                                transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) -> {
                                    dtde.acceptDrop(DnDConstants.ACTION_COPY)
                                    val files = runCatching {
                                        transferable.getTransferData(DataFlavor.javaFileListFlavor) as? List<File>
                                    }.getOrNull().orEmpty()
                                    files.map { it.absolutePath }
                                }
                                transferable.isDataFlavorSupported(DataFlavor.stringFlavor) -> {
                                    dtde.acceptDrop(DnDConstants.ACTION_COPY)
                                    val text = runCatching {
                                        transferable.getTransferData(DataFlavor.stringFlavor) as? String
                                    }.getOrNull().orEmpty()
                                    text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                                }
                                else -> {
                                    dtde.rejectDrop()
                                    return
                                }
                            }
                            dtde.dropComplete(true)
                            if (rawPaths.isEmpty()) return

                            scope.launch {
                                val resolved = withContext(Dispatchers.IO) {
                                    container.mediaScanner.resolveDroppedPaths(rawPaths)
                                }
                                when {
                                    resolved.videos.isNotEmpty() -> {
                                        val extraSubs = resolved.subtitles.map { it.absolutePath }
                                        val items = resolved.videos.mapIndexed { idx, video ->
                                            val companion = container.mediaScanner
                                                .findCompanionSubtitles(File(video.path))
                                                .map { it.absolutePath }
                                            val merged = if (idx == 0) {
                                                (companion + extraSubs).distinct()
                                            } else {
                                                companion
                                            }
                                            DesktopMediaItem(
                                                mediaId = video.uriString,
                                                uri = video.uriString,
                                                title = prettyMediaTitle(video.displayName),
                                                durationMs = video.duration,
                                                externalSubtitles = merged,
                                            )
                                        }
                                        container.mpvEngine.setPlaylist(items, startIndex = 0, playWhenReady = true)
                                        shellController.isPlayerOpen = true
                                    }
                                    resolved.subtitles.isNotEmpty() -> {
                                        resolved.subtitles.forEachIndexed { idx, sub ->
                                            container.mpvEngine.addExternalSubtitle(sub.absolutePath, select = idx == 0)
                                        }
                                        shellController.dragNotice = "Loaded subtitle: ${resolved.subtitles.first().name}"
                                    }
                                    resolved.folders.isNotEmpty() -> {
                                        resolved.folders.forEach { dir ->
                                            container.preferencesStore.addCustomFolder(dir.absolutePath)
                                        }
                                        container.mediaScanner.refreshAsync()
                                        shellController.dragNotice = "Added ${resolved.folders.size} folder(s) to Library"
                                    }
                                }
                            }
                        }
                    },
                    true,
                )
                window.dropTarget = dropTarget
                onDispose {
                    window.dropTarget = previousTarget
                }
            }

            DesktopMainShell(
                container = container,
                windowState = windowState,
                shellController = shellController,
                keyboardGuard = keyboardGuard,
                onCloseRequested = ::handleClose,
            )
        }
    }
}
