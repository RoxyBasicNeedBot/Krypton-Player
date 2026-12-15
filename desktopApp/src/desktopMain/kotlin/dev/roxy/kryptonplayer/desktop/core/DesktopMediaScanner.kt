package dev.roxy.kryptonplayer.desktop.core

import dev.roxy.kryptonplayer.core.model.Folder
import dev.roxy.kryptonplayer.core.model.Sort
import dev.roxy.kryptonplayer.core.model.Video
import java.awt.FileDialog
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.io.File
import java.io.FilenameFilter
import java.net.URI
import java.util.Locale
import javax.swing.JFileChooser
import javax.swing.SwingUtilities
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class DesktopScanResult(
    val videos: List<Video>,
    val folders: List<Folder>,
    val scannedAtMs: Long,
)

data class DesktopDropResult(
    val videos: List<Video>,
    val subtitles: List<File>,
    val folders: List<File>,
)

/**
 * Local Windows media library scanner, native AWT/Swing file/folder picker,
 * and Drag-and-Drop path resolver producing `:core:model` [Video] and [Folder] items.
 */
class DesktopMediaScanner(
    private val preferencesStore: DesktopPreferencesStore,
    private val diagnostics: DesktopDiagnostics,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val scanMutex = Mutex()

    private val _videos = MutableStateFlow<List<Video>>(emptyList())
    val videos: StateFlow<List<Video>> = _videos.asStateFlow()

    private val _folders = MutableStateFlow<List<Folder>>(emptyList())
    val folders: StateFlow<List<Folder>> = _folders.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _lastScanAtMs = MutableStateFlow(0L)
    val lastScanAtMs: StateFlow<Long> = _lastScanAtMs.asStateFlow()

    fun defaultScanRoots(): List<File> {
        val homes = linkedSetOf<String>()
        System.getenv("USERPROFILE")?.trim()?.takeIf { it.isNotEmpty() }?.let { homes += it }
        System.getProperty("user.home")?.trim()?.takeIf { it.isNotEmpty() }?.let { homes += it }

        val roots = linkedSetOf<File>()
        for (home in homes) {
            val base = File(home)
            listOf("Videos", "Downloads", "Desktop").forEach { sub ->
                val dir = File(base, sub)
                if (dir.isDirectory) {
                    roots += dir
                }
            }
        }
        return roots.toList()
    }

    fun refreshAsync() {
        scope.launch {
            refresh()
        }
    }

    suspend fun refresh(): DesktopScanResult {
        val appPrefs = preferencesStore.appPreferences.value
        val libraryState = preferencesStore.libraryState.value
        return scan(
            customFolders = libraryState.customFolders,
            excludeFolders = appPrefs.excludeFolders,
            sortBy = appPrefs.sortBy,
            sortOrder = appPrefs.sortOrder,
        )
    }

    suspend fun scan(
        customFolders: List<String> = preferencesStore.libraryState.value.customFolders,
        excludeFolders: List<String> = preferencesStore.appPreferences.value.excludeFolders,
        sortBy: Sort.By = preferencesStore.appPreferences.value.sortBy,
        sortOrder: Sort.Order = preferencesStore.appPreferences.value.sortOrder,
    ): DesktopScanResult = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            _isScanning.value = true
            try {
                val roots = buildList {
                    addAll(defaultScanRoots())
                    customFolders.forEach { raw ->
                        val f = File(raw.trim())
                        if (f.isDirectory) add(f)
                    }
                }.distinctBy { normalizePath(it.absolutePath) }

                val excludedNormalized = excludeFolders
                    .map { normalizePath(it) }
                    .filter { it.isNotEmpty() }
                    .toSet()

                val watchHistory = preferencesStore.libraryState.value.watchHistory
                val visitedDirs = HashSet<String>()
                val seenVideoPaths = HashSet<String>()
                val scannedVideos = ArrayList<Video>()

                for (root in roots) {
                    scanDirectoryRecursive(
                        dir = root,
                        excludedNormalized = excludedNormalized,
                        visitedDirs = visitedDirs,
                        seenVideoPaths = seenVideoPaths,
                        watchHistory = watchHistory,
                        outVideos = scannedVideos,
                        depth = 0,
                    )
                }

                val sorter = Sort(by = sortBy, order = sortOrder)
                val sortedVideos = scannedVideos.sortedWith(sorter.videoComparator())

                val groupedByFolder = sortedVideos.groupBy { it.parentPath }
                val folderList = groupedByFolder.mapNotNull { (folderPath, items) ->
                    if (folderPath.isBlank() || items.isEmpty()) return@mapNotNull null
                    val dirFile = File(folderPath)
                    val totalSize = items.sumOf { it.size }
                    val dirModified = dirFile.lastModified().takeIf { it > 0L }
                        ?: (items.maxOfOrNull { it.dateModified } ?: 0L)
                    Folder(
                        name = dirFile.name.ifBlank { dirFile.absolutePath },
                        path = dirFile.absolutePath,
                        dateModified = dirModified,
                        parentPath = dirFile.parentFile?.absolutePath,
                        formattedMediaSize = formatFileSize(totalSize),
                        mediaList = items.sortedWith(sorter.videoComparator()),
                        folderList = emptyList(),
                    )
                }.sortedWith(sorter.folderComparator())

                val now = System.currentTimeMillis()
                _videos.value = sortedVideos
                _folders.value = folderList
                _lastScanAtMs.value = now

                diagnostics.log(
                    "SCANNER",
                    "INFO",
                    "Scanned ${roots.size} root(s): found ${sortedVideos.size} video(s) across ${folderList.size} folder(s)",
                )

                DesktopScanResult(
                    videos = sortedVideos,
                    folders = folderList,
                    scannedAtMs = now,
                )
            } finally {
                _isScanning.value = false
            }
        }
    }

    private fun scanDirectoryRecursive(
        dir: File,
        excludedNormalized: Set<String>,
        visitedDirs: MutableSet<String>,
        seenVideoPaths: MutableSet<String>,
        watchHistory: Map<String, Long>,
        outVideos: MutableList<Video>,
        depth: Int,
    ) {
        if (depth > MAX_SCAN_DEPTH || !dir.isDirectory) return
        val dirNorm = normalizePath(dir.absolutePath)
        if (isExcludedPath(dirNorm, excludedNormalized)) return
        if (dir.name in IGNORED_DIR_NAMES || dir.name.startsWith(".")) return

        val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (!visitedDirs.add(normalizePath(canonical))) return

        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                scanDirectoryRecursive(
                    dir = child,
                    excludedNormalized = excludedNormalized,
                    visitedDirs = visitedDirs,
                    seenVideoPaths = seenVideoPaths,
                    watchHistory = watchHistory,
                    outVideos = outVideos,
                    depth = depth + 1,
                )
            } else if (child.isFile && isVideoFile(child)) {
                val fileNorm = normalizePath(child.absolutePath)
                if (seenVideoPaths.add(fileNorm)) {
                    outVideos += fileToVideo(child, watchHistory)
                }
            }
        }
    }

    fun fileToVideo(
        file: File,
        watchHistory: Map<String, Long> = preferencesStore.libraryState.value.watchHistory,
    ): Video {
        val absPath = file.absolutePath
        val uriString = file.toURI().toString()
        val size = runCatching { file.length() }.getOrDefault(0L)
        val mod = runCatching { file.lastModified() }.getOrDefault(0L)
        val pos = watchHistory[uriString] ?: watchHistory[absPath] ?: 0L
        return Video(
            id = stablePathId(absPath),
            path = absPath,
            parentPath = file.parentFile?.absolutePath.orEmpty(),
            duration = 0L,
            uriString = uriString,
            nameWithExtension = file.name,
            width = 0,
            height = 0,
            size = size,
            playbackPosition = pos,
            dateModified = mod,
            formattedDuration = "",
            formattedFileSize = formatFileSize(size),
            format = file.extension.lowercase(Locale.ROOT).takeIf { it.isNotBlank() },
            lastPlayedAt = null,
            artworkUri = findCompanionThumbnailUri(file),
            isImage = false,
        )
    }

    fun findCompanionSubtitles(videoFile: File): List<File> {
        val parent = videoFile.parentFile ?: return emptyList()
        val baseName = videoFile.nameWithoutExtension
        if (baseName.isBlank()) return emptyList()
        return SUBTITLE_EXTENSIONS.mapNotNull { ext ->
            File(parent, "$baseName.$ext").takeIf { it.isFile }
        }
    }

    fun resolveDroppedPaths(rawPaths: List<String>): DesktopDropResult {
        val watchHistory = preferencesStore.libraryState.value.watchHistory
        val excludeSet = preferencesStore.appPreferences.value.excludeFolders
            .map { normalizePath(it) }
            .filter { it.isNotEmpty() }
            .toSet()

        val videos = ArrayList<Video>()
        val subtitles = ArrayList<File>()
        val folders = ArrayList<File>()
        val visitedDirs = HashSet<String>()
        val seenVideos = HashSet<String>()
        val seenSubs = HashSet<String>()

        for (raw in rawPaths) {
            val file = parseRawPathToFile(raw) ?: continue
            if (!file.exists()) continue

            if (file.isDirectory) {
                folders += file
                scanDroppedDirectory(
                    dir = file,
                    excludedNormalized = excludeSet,
                    visitedDirs = visitedDirs,
                    seenVideos = seenVideos,
                    seenSubs = seenSubs,
                    watchHistory = watchHistory,
                    outVideos = videos,
                    outSubs = subtitles,
                    depth = 0,
                )
            } else if (file.isFile) {
                if (isVideoFile(file)) {
                    val norm = normalizePath(file.absolutePath)
                    if (seenVideos.add(norm)) {
                        videos += fileToVideo(file, watchHistory)
                    }
                } else if (isSubtitleFile(file)) {
                    val norm = normalizePath(file.absolutePath)
                    if (seenSubs.add(norm)) {
                        subtitles += file
                    }
                }
            }
        }

        return DesktopDropResult(
            videos = videos,
            subtitles = subtitles,
            folders = folders,
        )
    }

    private fun scanDroppedDirectory(
        dir: File,
        excludedNormalized: Set<String>,
        visitedDirs: MutableSet<String>,
        seenVideos: MutableSet<String>,
        seenSubs: MutableSet<String>,
        watchHistory: Map<String, Long>,
        outVideos: MutableList<Video>,
        outSubs: MutableList<File>,
        depth: Int,
    ) {
        if (depth > MAX_SCAN_DEPTH || !dir.isDirectory) return
        val norm = normalizePath(dir.absolutePath)
        if (isExcludedPath(norm, excludedNormalized)) return
        val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
        if (!visitedDirs.add(normalizePath(canonical))) return

        dir.listFiles()?.forEach { child ->
            when {
                child.isDirectory -> scanDroppedDirectory(
                    dir = child,
                    excludedNormalized = excludedNormalized,
                    visitedDirs = visitedDirs,
                    seenVideos = seenVideos,
                    seenSubs = seenSubs,
                    watchHistory = watchHistory,
                    outVideos = outVideos,
                    outSubs = outSubs,
                    depth = depth + 1,
                )
                child.isFile && isVideoFile(child) -> {
                    val fNorm = normalizePath(child.absolutePath)
                    if (seenVideos.add(fNorm)) {
                        outVideos += fileToVideo(child, watchHistory)
                    }
                }
                child.isFile && isSubtitleFile(child) -> {
                    val sNorm = normalizePath(child.absolutePath)
                    if (seenSubs.add(sNorm)) {
                        outSubs += child
                    }
                }
            }
        }
    }

    suspend fun pickVideoFiles(owner: Frame? = null): List<File> = runAwtOnEdt {
        if (GraphicsEnvironment.isHeadless()) return@runAwtOnEdt emptyList()
        val dialog = FileDialog(owner, "Select Video Files", FileDialog.LOAD).apply {
            isMultipleMode = true
            directory = defaultScanRoots().firstOrNull()?.absolutePath
            file = VIDEO_EXTENSIONS.joinToString(";") { "*.$it" }
            filenameFilter = FilenameFilter { dir, name ->
                val target = File(dir, name)
                target.isDirectory || isVideoFile(target)
            }
            isVisible = true
        }
        val selected = dialog.files?.filter { it.isFile && isVideoFile(it) }.orEmpty()
        if (selected.isNotEmpty()) {
            selected
        } else {
            val singleDir = dialog.directory
            val singleFile = dialog.file
            if (!singleDir.isNullOrBlank() && !singleFile.isNullOrBlank()) {
                listOf(File(singleDir, singleFile)).filter { it.isFile }
            } else {
                emptyList()
            }
        }
    }

    suspend fun pickFolder(owner: Frame? = null): File? = runAwtOnEdt {
        if (GraphicsEnvironment.isHeadless()) return@runAwtOnEdt null
        runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
        val chooser = JFileChooser(defaultScanRoots().firstOrNull()).apply {
            dialogTitle = "Select Media Folder"
            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            isAcceptAllFileFilterUsed = false
        }
        val result = chooser.showOpenDialog(owner)
        if (result == JFileChooser.APPROVE_OPTION) {
            chooser.selectedFile?.takeIf { it.isDirectory }
        } else {
            null
        }
    }

    suspend fun pickSubtitleFile(owner: Frame? = null): File? = runAwtOnEdt {
        if (GraphicsEnvironment.isHeadless()) return@runAwtOnEdt null
        val useFileDialog = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
        if (useFileDialog) {
            val dialog = FileDialog(owner, "Select Subtitle File", FileDialog.LOAD).apply {
                isMultipleMode = false
                directory = defaultScanRoots().firstOrNull()?.absolutePath
                file = SUBTITLE_EXTENSIONS.joinToString(";") { "*.$it" }
                filenameFilter = FilenameFilter { dir, name ->
                    val target = File(dir, name)
                    target.isDirectory || isSubtitleFile(target)
                }
                isVisible = true
            }
            val dir = dialog.directory
            val name = dialog.file
            if (!dir.isNullOrBlank() && !name.isNullOrBlank()) {
                File(dir, name).takeIf { it.isFile }
            } else {
                null
            }
        } else {
            runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
            val chooser = JFileChooser(defaultScanRoots().firstOrNull()).apply {
                dialogTitle = "Select Subtitle File"
                fileSelectionMode = JFileChooser.FILES_ONLY
                fileFilter = FileNameExtensionFilter(
                    "Subtitle files (${SUBTITLE_EXTENSIONS.joinToString(", ")})",
                    *SUBTITLE_EXTENSIONS.toTypedArray(),
                )
            }
            if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
                chooser.selectedFile?.takeIf { it.isFile }
            } else {
                null
            }
        }
    }

    private suspend fun <T> runAwtOnEdt(block: () -> T): T = withContext(Dispatchers.IO) {
        if (SwingUtilities.isEventDispatchThread()) {
            block()
        } else {
            var result: Result<T>? = null
            SwingUtilities.invokeAndWait {
                result = runCatching(block)
            }
            result!!.getOrThrow()
        }
    }

    private fun parseRawPathToFile(raw: String): File? {
        val cleaned = raw.trim().trim('"', '\'')
        if (cleaned.isEmpty()) return null
        if (cleaned.startsWith("file:", ignoreCase = true)) {
            return runCatching { File(URI(cleaned)) }.getOrNull()
        }
        return File(cleaned)
    }

    private fun findCompanionThumbnailUri(videoFile: File): String? {
        val parent = videoFile.parentFile ?: return null
        val noExt = videoFile.nameWithoutExtension
        val candidates = listOf(
            File(parent, "${videoFile.name}.thumb.jpg"),
            File(parent, "${videoFile.name}.thumb.png"),
            File(parent, "$noExt.jpg"),
            File(parent, "$noExt.jpeg"),
            File(parent, "$noExt.png"),
            File(parent, "$noExt.webp"),
        )
        return candidates.firstOrNull { it.isFile && it.length() > 0L }?.toURI()?.toString()
    }

    private fun isVideoFile(file: File): Boolean =
        file.extension.lowercase(Locale.ROOT) in VIDEO_EXTENSIONS

    private fun isSubtitleFile(file: File): Boolean =
        file.extension.lowercase(Locale.ROOT) in SUBTITLE_EXTENSIONS

    private fun isExcludedPath(dirNormalized: String, excludedNormalized: Set<String>): Boolean =
        excludedNormalized.any { excl ->
            dirNormalized == excl || dirNormalized.startsWith("$excl/")
        }

    private fun normalizePath(path: String): String =
        path.trim().replace('\\', '/').trimEnd('/').lowercase(Locale.ROOT)

    private fun stablePathId(path: String): Long {
        val normalized = normalizePath(path)
        var hash = -0x340d631b7bdddcdbL
        for (ch in normalized) {
            hash = hash xor ch.code.toLong()
            hash *= 0x100000001b3L
        }
        return hash and Long.MAX_VALUE
    }

    private fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.2f MB", mb)
            kb >= 1.0 -> String.format(Locale.US, "%.0f KB", kb)
            else -> "$bytes B"
        }
    }

    companion object {
        private const val MAX_SCAN_DEPTH = 12

        val VIDEO_EXTENSIONS: Set<String> = setOf(
            "mp4",
            "mkv",
            "avi",
            "mov",
            "wmv",
            "flv",
            "webm",
            "m4v",
            "mpg",
            "mpeg",
            "ts",
            "m2ts",
            "mts",
            "vob",
            "3gp",
            "3g2",
            "ogv",
            "rmvb",
            "asf",
            "divx",
            "f4v",
        )

        val SUBTITLE_EXTENSIONS: Set<String> = setOf(
            "srt",
            "ass",
            "ssa",
            "vtt",
            "sub",
            "ttml",
        )

        private val IGNORED_DIR_NAMES: Set<String> = setOf(
            "\$RECYCLE.BIN",
            "System Volume Information",
            "node_modules",
            ".git",
            "AppData",
        )
    }
}
