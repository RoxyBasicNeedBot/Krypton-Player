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

enum class KryptonModuleSettingKind(val wire: String) {
    TOGGLE("toggle"),
    SELECT("select"),
    SLIDER("slider"),
    TEXT("text"),
    ;

    companion object {
        fun parse(raw: String?): KryptonModuleSettingKind =
            entries.firstOrNull { it.wire == raw } ?: TEXT
    }
}

data class KryptonModuleSettingOption(
    val value: String,
    val label: String,
    val description: String? = null,
    val look: Map<String, String> = emptyMap(),
    val glass: Map<String, String> = emptyMap(),
)

data class KryptonModuleSetting(
    val key: String,
    val label: String,
    val description: String? = null,
    val group: String? = null,
    val kind: KryptonModuleSettingKind = KryptonModuleSettingKind.TEXT,
    val defaultValue: String = "",
    val options: List<KryptonModuleSettingOption> = emptyList(),
    val min: Float? = null,
    val max: Float? = null,
    val step: Float? = null,
    val whenCondition: String? = null,
    val lookOnTrue: Map<String, String> = emptyMap(),
    val glassOnTrue: Map<String, String> = emptyMap(),
)

data class KryptonModuleColors(
    val accentHex: String? = null,
    val backgroundHex: String? = null,
    val surfaceHex: String? = null,
    val inkHex: String? = null,
    val mutedHex: String? = null,
    val lineHex: String? = null,
    val pressHex: String? = null,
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
    val backdropShaderFiles: List<String> = emptyList(),
    val shaderValidationErrors: Map<String, String> = emptyMap(),
    val fontPath: String? = null,
    val endpoints: List<String> = emptyList(),
    val resources: List<String> = emptyList(),
    val isBuiltIn: Boolean = false,
    val settings: List<KryptonModuleSetting> = emptyList(),
    val settingValues: Map<String, String> = emptyMap(),
    val rawLook: Map<String, String> = emptyMap(),
    val rawThemeColors: Map<String, String> = emptyMap(),
    val rawThemeSettings: Map<String, String> = emptyMap(),
    val rawGlass: Map<String, String> = emptyMap(),
    val glassBlurDp: Float? = null,
    val glassBlurRangeMin: Float? = null,
    val glassBlurRangeMax: Float? = null,
    val glassBlurByKey: String? = null,
    val glassTintHex: String? = null,
    val glassRimHex: String? = null,
    val glassSheen: Float? = null,
    val tabIconPaths: Map<String, String> = emptyMap(),
    val pageCount: Int = 0,
    val manifestSourceKind: String = "zip",
) {
    val hasValidShaders: Boolean
        get() = shaderFiles.isNotEmpty() && shaderValidationErrors.isEmpty()

    val isLookModule: Boolean
        get() = category == KryptonModuleCategory.LOOKS

    fun effectiveSettingValues(): Map<String, String> = buildMap {
        settings.forEach { put(it.key, it.defaultValue) }
        settingValues.forEach { (k, v) -> put(k, v) }
    }
}

/** Merged visual tokens from all enabled [KryptonModuleCategory.LOOKS] modules by priority. */
data class KryptonActiveLook(
    val moduleId: String? = null,
    val moduleName: String? = null,
    val accentColorArgb: Long? = null,
    val backgroundColorArgb: Long? = null,
    val surfaceColorArgb: Long? = null,
    val inkColorArgb: Long? = null,
    val mutedColorArgb: Long? = null,
    val lineColorArgb: Long? = null,
    val pureBlack: Boolean? = null,
    val cardCornerDp: Float? = null,
    val switchOnColorArgb: Long? = null,
    val switchShape: String? = null,
    val glassEnabled: Boolean = false,
    val glassTintColorArgb: Long? = null,
    val glassRimColorArgb: Long? = null,
    val glassSheenAlpha: Float? = null,
    val glassBlurDp: Float? = null,
    val liquidness: Float? = null,
    val glassButtons: Boolean? = null,
    val glassMenus: Boolean? = null,
    val glassTabs: Boolean? = null,
    val barMaterial: String? = null,
    val barPlace: String? = null,
    val barLabels: String? = null,
    val tabIconPaths: Map<String, String> = emptyMap(),
    val coverStyle: String? = null,
    val progressiveBlur: Boolean? = null,
    val elementBlur: Boolean? = null,
    val blurEnabled: Boolean? = null,
    val glassShaderSource: String? = null,
    val backdropShaderSource: String? = null,
    val fontPath: String? = null,
    val activeCount: Int = 0,
) {
    val hasCustomTheme: Boolean
        get() = accentColorArgb != null ||
            backgroundColorArgb != null ||
            surfaceColorArgb != null ||
            pureBlack != null ||
            cardCornerDp != null ||
            switchOnColorArgb != null
}

/** Preview returned after downloading & validating a candidate module before committing install. */
data class KryptonModulePreview(
    val stagingId: String,
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val category: KryptonModuleCategory,
    val flairs: List<String>,
    val origin: KryptonModuleOrigin,
    val sourceLabel: String,
    val iconPath: String?,
    val accentHex: String?,
    val settingsCount: Int,
    val shaderCount: Int,
    val pageCount: Int,
    val endpoints: List<String>,
    val warnings: List<String>,
    val isUpdate: Boolean,
)

sealed interface KryptonModuleCheckResult {
    data class Ready(val preview: KryptonModulePreview) : KryptonModuleCheckResult
    data class Failure(val reason: String) : KryptonModuleCheckResult
}

sealed interface KryptonModuleImportResult {
    data class Success(val entry: KryptonModuleEntry, val warnings: List<String> = emptyList()) : KryptonModuleImportResult
    data class Failure(val reason: String) : KryptonModuleImportResult
}

sealed interface KryptonEndpointProbeResult {
    data class Ok(val code: Int, val latencyMs: Long) : KryptonEndpointProbeResult
    data class Failed(val reason: String) : KryptonEndpointProbeResult
}

private val moduleHexRegex = Regex("""^[0-9a-fA-F]+$""")

fun parseModuleHexArgb(raw: String?): Long? {
    val cleaned = raw?.trim()?.removePrefix("#") ?: return null
    if (!moduleHexRegex.matches(cleaned)) return null
    return when (cleaned.length) {
        6 -> cleaned.toLongOrNull(16)?.or(0xFF000000L)
        8 -> cleaned.toLongOrNull(16)
        else -> null
    }
}

fun matchesModuleSettingCondition(condition: String?, values: Map<String, String>): Boolean {
    val raw = condition?.trim().orEmpty()
    if (raw.isEmpty()) return true
    if (raw.contains("||")) {
        val parts = raw.split("||").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.isEmpty()) true else parts.any { matchesModuleSettingCondition(it, values) }
    }
    if (raw.contains("&&")) {
        val parts = raw.split("&&").map { it.trim() }.filter { it.isNotEmpty() }
        return if (parts.isEmpty()) true else parts.all { matchesModuleSettingCondition(it, values) }
    }
    return when {
        raw.contains("!=") -> {
            val k = raw.substringBefore("!=").trim()
            val v = raw.substringAfter("!=").trim().unquoteModuleLiteral()
            !values[k].orEmpty().equals(v, ignoreCase = true)
        }
        raw.contains("==") -> {
            val k = raw.substringBefore("==").trim()
            val v = raw.substringAfter("==").trim().unquoteModuleLiteral()
            values[k].orEmpty().equals(v, ignoreCase = true)
        }
        raw.contains('=') -> {
            val k = raw.substringBefore('=').trim()
            val v = raw.substringAfter('=').trim().unquoteModuleLiteral()
            values[k].orEmpty().equals(v, ignoreCase = true)
        }
        raw.startsWith('!') -> !isModuleTruthy(values[raw.substring(1).trim()])
        else -> isModuleTruthy(values[raw])
    }
}

private fun String.unquoteModuleLiteral(): String =
    if (length >= 2 && ((first() == '"' && last() == '"') || (first() == '\'' && last() == '\''))) {
        substring(1, length - 1)
    } else {
        this
    }

private fun isModuleTruthy(raw: String?): Boolean = when (raw?.trim()?.lowercase()) {
    "true", "1", "yes", "on" -> true
    else -> false
}
