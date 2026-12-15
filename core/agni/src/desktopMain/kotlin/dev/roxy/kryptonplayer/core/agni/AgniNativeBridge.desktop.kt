package dev.roxy.kryptonplayer.core.agni

import java.io.File

/**
 * Desktop JVM bridge for optional Agni native binaries (`krypton_agni.dll` / `libkrypton_agni`).
 * Falls back cleanly to Kotlin implementations when no native library is bundled.
 */
internal actual object AgniNativeBridge {
    private val loadAttempted: Boolean by lazy {
        loadFromAppResources() || loadFromLibraryPath()
    }

    private fun loadFromAppResources(): Boolean {
        val resourceDir = System.getProperty("compose.application.resources.dir")
        if (resourceDir.isNullOrBlank()) return false
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        val libFileName = when {
            osName.contains("win") -> "krypton_agni.dll"
            osName.contains("mac") -> "libkrypton_agni.dylib"
            else -> "libkrypton_agni.so"
        }
        val candidate = File(resourceDir, libFileName)
        if (!candidate.isFile) return false
        return try {
            System.load(candidate.absolutePath)
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun loadFromLibraryPath(): Boolean = try {
        System.loadLibrary("krypton_agni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    actual fun isLoaded(): Boolean = loadAttempted

    actual fun version(): Int = nativeVersion()

    actual fun normalizeTitle(raw: String): String = nativeNormalizeTitle(raw)

    actual fun scoreCandidate(query: String, title: String): Int = nativeScoreCandidate(query, title)

    actual fun sanitizeLog(line: String): String = nativeSanitizeLog(line)

    @JvmStatic
    external fun nativeVersion(): Int

    @JvmStatic
    external fun nativeNormalizeTitle(raw: String): String

    @JvmStatic
    external fun nativeScoreCandidate(query: String, title: String): Int

    @JvmStatic
    external fun nativeSanitizeLog(line: String): String
}
