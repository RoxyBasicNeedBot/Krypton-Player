package dev.roxy.kryptonplayer.core.data.modules

/** Shelves displayed in Krypton Player's Settings -> Modules hub. */
enum class KryptonModuleCategory(val wire: String, val label: String) {
    LOOKS("looks", "Looks"),
    SOURCES("sources", "Sources"),
    SUBTITLES("subtitles", "Subtitles"),
    TOOLS("tools", "Tools"),
    ;

    companion object {
        fun parse(raw: String?): KryptonModuleCategory {
            val normalized = raw?.trim()?.lowercase()?.replace('-', '_')?.replace(' ', '_').orEmpty()
            return when (normalized) {
                "look", "looks", "theme", "skin", "interface", "player" -> LOOKS
                "source", "sources", "stream", "network", "catalog" -> SOURCES
                "subtitle", "subtitles", "lyrics", "lyric", "caption", "captions" -> SUBTITLES
                else -> TOOLS
            }
        }
    }
}

enum class KryptonModuleOrigin(val wire: String, val label: String) {
    BUILT_IN("built_in", "Built-in"),
    FILE("file", "ZIP Pack"),
    WEB("web", "GitHub / Web"),
    ;

    companion object {
        fun parse(raw: String?): KryptonModuleOrigin =
            entries.firstOrNull { it.wire == raw } ?: FILE
    }
}

data class KryptonModuleColors(
    val accentHex: String? = null,
    val backgroundHex: String? = null,
    val surfaceHex: String? = null,
    val inkHex: String? = null,
    val mutedHex: String? = null,
    val pureBlack: Boolean? = null,
)

data class KryptonModuleEntry(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String = "",
    val category: KryptonModuleCategory = KryptonModuleCategory.LOOKS,
    val flairs: List<String> = emptyList(),
    val origin: KryptonModuleOrigin = KryptonModuleOrigin.FILE,
    val enabled: Boolean = false,
    val priority: Int = 0,
    val addedAt: Long = 0L,
    val sourceUrl: String? = null,
    val iconPath: String? = null,
    val bannerPath: String? = null,
    val colors: KryptonModuleColors = KryptonModuleColors(),
    val shaderFiles: List<String> = emptyList(),
    val glassShaderFile: String? = null,
    val backdropShaderFile: String? = null,
    val shaderValidationErrors: Map<String, String> = emptyMap(),
    val fontPath: String? = null,
    val endpoints: List<String> = emptyList(),
    val isBuiltIn: Boolean = false,
) {
    val hasValidShaders: Boolean
        get() = shaderFiles.isNotEmpty() && shaderValidationErrors.isEmpty()

    val isLookModule: Boolean
        get() = category == KryptonModuleCategory.LOOKS
}

/** Merged visual tokens from all enabled [KryptonModuleCategory.LOOKS] modules by priority. */
data class KryptonActiveLook(
    val moduleId: String? = null,
    val moduleName: String? = null,
    val accentColorArgb: Long? = null,
    val backgroundColorArgb: Long? = null,
    val surfaceColorArgb: Long? = null,
    val pureBlack: Boolean? = null,
    val glassShaderSource: String? = null,
    val backdropShaderSource: String? = null,
    val fontPath: String? = null,
    val activeCount: Int = 0,
) {
    val hasCustomTheme: Boolean
        get() = accentColorArgb != null || backgroundColorArgb != null || surfaceColorArgb != null || pureBlack != null
}

sealed interface KryptonModuleImportResult {
    data class Success(val entry: KryptonModuleEntry, val warnings: List<String> = emptyList()) : KryptonModuleImportResult
    data class Failure(val reason: String) : KryptonModuleImportResult
}

internal fun parseModuleHexArgb(raw: String?): Long? {
    val cleaned = raw?.trim()?.removePrefix("#") ?: return null
    return when (cleaned.length) {
        6 -> cleaned.toLongOrNull(16)?.or(0xFF000000L)
        8 -> cleaned.toLongOrNull(16)
        else -> null
    }
}
