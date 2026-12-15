package dev.roxy.kryptonplayer.desktop.core

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Store-safe Windows directory and bundled resource locator.
 *
 * All user data, datastores, TDLib session files, caches, shaders, and logs
 * live strictly under `%LOCALAPPDATA%\KryptonPlayer` (never `Program Files` or `HKLM`).
 */
object DesktopPaths {

    private const val APP_FOLDER_NAME = "KryptonPlayer"
    private const val DEVICE_ID_FILE_NAME = "device_id"

    private val KNOWN_NATIVE_DLLS = listOf(
        "libmpv-2.dll",
        "mpv-2.dll",
        "mpv-1.dll",
        "tdjni.dll",
        "libcrypto-3-x64.dll",
        "libssl-3-x64.dll",
        "zlib1.dll",
    )

    private val deviceIdLock = Any()
    private val shaderInstallLock = Any()

    @Volatile
    private var cachedDeviceId: String? = null

    val rootDir: File by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")?.trim()?.takeIf { it.isNotEmpty() }
        val baseDir = if (localAppData != null) {
            File(localAppData)
        } else {
            val userHome = System.getProperty("user.home")?.trim()?.takeIf { it.isNotEmpty() } ?: "."
            File(File(userHome, "AppData"), "Local")
        }
        File(baseDir, APP_FOLDER_NAME).apply { mkdirs() }
    }

    val datastoreDir: File by lazy { File(rootDir, "datastore").apply { mkdirs() } }
    val tdlibDir: File by lazy { File(rootDir, "tdlib").apply { mkdirs() } }
    val cacheDir: File by lazy { File(rootDir, "cache").apply { mkdirs() } }
    val imageCacheDir: File by lazy { File(cacheDir, "images").apply { mkdirs() } }
    val subtitleCacheDir: File by lazy { File(cacheDir, "subtitles").apply { mkdirs() } }
    val logsDir: File by lazy { File(rootDir, "logs").apply { mkdirs() } }
    val shadersDir: File by lazy { File(rootDir, "shaders").apply { mkdirs() } }
    val anime4kShadersDir: File by lazy { File(shadersDir, "anime4k").apply { mkdirs() } }
    val hdrToysShadersDir: File by lazy { File(shadersDir, "hdr-toys").apply { mkdirs() } }
    val offlineMediaDir: File by lazy { File(rootDir, "offline_media").apply { mkdirs() } }

    fun ensureDirectories() {
        rootDir.mkdirs()
        datastoreDir.mkdirs()
        tdlibDir.mkdirs()
        cacheDir.mkdirs()
        imageCacheDir.mkdirs()
        subtitleCacheDir.mkdirs()
        logsDir.mkdirs()
        shadersDir.mkdirs()
        anime4kShadersDir.mkdirs()
        hdrToysShadersDir.mkdirs()
        offlineMediaDir.mkdirs()
    }

    fun nativeSearchCandidateDirs(): List<File> {
        val candidates = LinkedHashSet<File>()

        val resourcesProp = System.getProperty("compose.application.resources.dir")?.trim()?.takeIf { it.isNotEmpty() }
        if (resourcesProp != null) {
            val resDir = File(resourcesProp)
            candidates += resDir
            candidates += File(resDir, "windows-x64")
            resDir.parentFile?.let { parent ->
                candidates += parent
                candidates += File(parent, "windows-x64")
                candidates += File(parent, "bin")
            }
        }

        val userDirProp = System.getProperty("user.dir")?.trim()?.takeIf { it.isNotEmpty() }
        if (userDirProp != null) {
            val userDir = File(userDirProp)
            candidates += userDir
            candidates += File(userDir, "windows-x64")
            candidates += File(File(userDir, "resources"), "windows-x64")
            candidates += File(File(File(userDir, "desktopApp"), "resources"), "windows-x64")
        }

        candidates += File("desktopApp/resources/windows-x64")
        candidates += File("resources/windows-x64")

        return candidates.filter { it.isDirectory }
    }

    fun resolveBundledNativeDir(): File? {
        val dirs = nativeSearchCandidateDirs()
        for (dir in dirs) {
            val hasAnyKnownDll = KNOWN_NATIVE_DLLS.any { dllName ->
                File(dir, dllName).isFile
            }
            if (hasAnyKnownDll) {
                return dir
            }
        }
        return null
    }

    fun findNativeLibraryFile(vararg fileNames: String): File? {
        val dirs = nativeSearchCandidateDirs()
        for (dir in dirs) {
            for (name in fileNames) {
                val candidate = File(dir, name)
                if (candidate.isFile) {
                    return candidate
                }
            }
        }
        return null
    }

    fun resolveBundledShadersDir(subDir: String = "anime4k"): File? {
        val candidates = LinkedHashSet<File>()
        val resourcesProp = System.getProperty("compose.application.resources.dir")?.trim()?.takeIf { it.isNotEmpty() }
        if (resourcesProp != null) {
            val resDir = File(resourcesProp)
            candidates += File(File(resDir, "shaders"), subDir)
            candidates += File(File(File(resDir, "common"), "shaders"), subDir)
            resDir.parentFile?.let { parent ->
                candidates += File(File(parent, "shaders"), subDir)
            }
        }

        val userDirProp = System.getProperty("user.dir")?.trim()?.takeIf { it.isNotEmpty() }
        if (userDirProp != null) {
            val userDir = File(userDirProp)
            candidates += File(File(userDir, "shaders"), subDir)
            candidates += File(File(File(File(userDir, "resources"), "common"), "shaders"), subDir)
            candidates += File(File(File(File(File(userDir, "desktopApp"), "resources"), "common"), "shaders"), subDir)
        }

        candidates += File("desktopApp/resources/common/shaders/$subDir")
        candidates += File("resources/common/shaders/$subDir")
        candidates += File(shadersDir, subDir)

        return candidates.firstOrNull { dir ->
            dir.isDirectory && dir.walkTopDown().any { it.isFile && it.name.endsWith(".glsl", ignoreCase = true) }
        }
    }

    fun ensureBundledShadersInstalled(): File {
        synchronized(shaderInstallLock) {
            ensureDirectories()
            installShaderTree(subDir = "anime4k", targetDir = anime4kShadersDir)
            installShaderTree(subDir = "hdr-toys", targetDir = hdrToysShadersDir)
            return shadersDir
        }
    }

    private fun installShaderTree(subDir: String, targetDir: File) {
        val sourceDir = resolveBundledShadersDir(subDir) ?: return
        if (sourceDir.canonicalFile == targetDir.canonicalFile) return
        sourceDir.walkTopDown().forEach { src ->
            if (!src.isFile || !src.name.endsWith(".glsl", ignoreCase = true)) return@forEach
            val relativePath = sourceDir.toPath().relativize(src.toPath()).toString()
            val dest = File(targetDir, relativePath)
            if (!dest.exists() || dest.length() != src.length()) {
                dest.parentFile?.mkdirs()
                runCatching { src.copyTo(dest, overwrite = true) }
            }
        }
    }

    fun getOrCreateDeviceId(): String {
        cachedDeviceId?.takeIf { it.isNotBlank() }?.let { return it }
        synchronized(deviceIdLock) {
            cachedDeviceId?.takeIf { it.isNotBlank() }?.let { return it }
            ensureDirectories()
            val file = File(rootDir, DEVICE_ID_FILE_NAME)
            if (file.isFile) {
                val existing = runCatching { file.readText(Charsets.UTF_8).trim() }.getOrNull()
                if (!existing.isNullOrBlank()) {
                    cachedDeviceId = existing
                    return existing
                }
            }
            val generated = UUID.randomUUID().toString().replace("-", "").take(16)
            writeTextAtomically(file, generated)
            cachedDeviceId = generated
            return generated
        }
    }

    fun writeTextAtomically(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmpFile = File(target.parentFile, "${target.name}.tmp")
        tmpFile.writeText(content, Charsets.UTF_8)
        try {
            Files.move(
                tmpFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmpFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }
}
