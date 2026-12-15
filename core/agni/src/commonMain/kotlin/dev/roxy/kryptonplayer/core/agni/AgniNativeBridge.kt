package dev.roxy.kryptonplayer.core.agni

/**
 * Platform-specific native bridge for compiled Agni native binaries (`krypton_agni`).
 */
internal expect object AgniNativeBridge {
    fun isLoaded(): Boolean

    fun version(): Int

    fun normalizeTitle(raw: String): String

    fun scoreCandidate(query: String, title: String): Int

    fun sanitizeLog(line: String): String
}
