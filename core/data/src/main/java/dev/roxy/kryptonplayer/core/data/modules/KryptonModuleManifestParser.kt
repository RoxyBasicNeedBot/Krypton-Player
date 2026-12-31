package dev.roxy.kryptonplayer.core.data.modules

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI

sealed interface ParsedModuleUrl {
    data class GitHubDirectAsset(val url: String) : ParsedModuleUrl
    data class GitHubBlobManifest(val owner: String, val repo: String, val branch: String, val path: String, val rawUrl: String) : ParsedModuleUrl
    data class GitHubReleaseTag(val owner: String, val repo: String, val tag: String) : ParsedModuleUrl
    data class GitHubTree(val owner: String, val repo: String, val branch: String, val subPath: String?) : ParsedModuleUrl
    data class GitHubRepo(val owner: String, val repo: String) : ParsedModuleUrl
    data class GitLabRepo(val ownerPath: String, val repo: String, val branch: String? = null) : ParsedModuleUrl
    data class CodebergRepo(val owner: String, val repo: String, val branch: String? = null) : ParsedModuleUrl
    data class DirectManifest(val url: String) : ParsedModuleUrl
    data class DirectZip(val url: String) : ParsedModuleUrl
}

internal object KryptonModuleManifestParser {
    private val moduleManifestKeys = setOf(
        "look", "theme", "settings", "glass", "bar", "mini", "player", "players",
        "pages", "sheet", "lockScreen", "lockScreens", "shaders", "font",
        "endpoints", "apiUrl", "resources", "category", "flairs", "code", "url",
    )
    private val pwaOnlyKeys = setOf("start_url", "display", "short_name", "icons")
    private val ignoredGitHubSections = setOf(
        "issues", "pull", "pulls", "actions", "wiki", "discussions",
        "commits", "commit", "compare", "projects", "security", "pulse", "graphs", "settings",
    )

    fun normalizeModuleUrl(raw: String): String? {
        val cleaned = raw.trim().trim('"', '\'', '<', '>').trim()
        if (cleaned.isEmpty() || cleaned.any { it.isWhitespace() }) return null
        val candidate = when {
            cleaned.startsWith("https://", ignoreCase = true) -> cleaned
            cleaned.startsWith("http://", ignoreCase = true) -> return null
            cleaned.contains("://") -> return null
            cleaned.startsWith("www.github.com/", ignoreCase = true) ||
                cleaned.startsWith("www.gitlab.com/", ignoreCase = true) ||
                cleaned.startsWith("www.codeberg.org/", ignoreCase = true) ->
                "https://" + cleaned.replaceFirst(Regex("""^www\.""", RegexOption.IGNORE_CASE), "")
            cleaned.startsWith("github.com/", ignoreCase = true) ||
                cleaned.startsWith("gitlab.com/", ignoreCase = true) ||
                cleaned.startsWith("codeberg.org/", ignoreCase = true) ||
                cleaned.startsWith("raw.githubusercontent.com/", ignoreCase = true) ||
                cleaned.startsWith("codeload.github.com/", ignoreCase = true) ->
                "https://$cleaned"
            cleaned.contains('.') && !cleaned.startsWith("/") -> "https://$cleaned"
            else -> return null
        }
        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) return null
        // Canonicalize www.github.com -> github.com so GitHub parsers match cleanly.
        return when (uri.host?.lowercase()) {
            "www.github.com", "www.gitlab.com", "www.codeberg.org" ->
                candidate.replaceFirst(Regex("""^https://www\.""", RegexOption.IGNORE_CASE), "https://")
            else -> candidate
        }
    }

    fun parseModuleUrl(normalizedHttpsUrl: String): ParsedModuleUrl? {
        val uri = runCatching { URI(normalizedHttpsUrl) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val pathNoTrailing = (uri.path ?: "").trimEnd('/')
        val segments = pathNoTrailing.split('/').filter { it.isNotBlank() }

        if (host == "github.com" && segments.size >= 2) {
            val owner = segments[0]
            val repo = segments[1].removeSuffix(".git").removeSuffix(".GIT")
            if (owner.isBlank() || repo.isBlank()) return null
            if (segments.size == 2) {
                return ParsedModuleUrl.GitHubRepo(owner, repo)
            }
            val section = segments[2].lowercase()
            if (section in ignoredGitHubSections) return null

            return when (section) {
                "releases" -> when {
                    segments.size == 3 -> ParsedModuleUrl.GitHubRepo(owner, repo)
                    segments.size == 4 && segments[3].equals("latest", ignoreCase = true) ->
                        ParsedModuleUrl.GitHubRepo(owner, repo)
                    segments.size >= 5 && segments[3].equals("tag", ignoreCase = true) ->
                        ParsedModuleUrl.GitHubReleaseTag(owner, repo, segments.drop(4).joinToString("/"))
                    segments.size >= 6 && segments[3].equals("download", ignoreCase = true) &&
                        pathNoTrailing.endsWith(".zip", ignoreCase = true) ->
                        ParsedModuleUrl.GitHubDirectAsset(normalizedHttpsUrl)
                    else -> null
                }
                "blob" -> {
                    if (segments.size >= 5 && pathNoTrailing.endsWith(".json", ignoreCase = true)) {
                        val branch = segments[3]
                        val filePath = segments.drop(4).joinToString("/")
                        val rawUrl = "https://raw.githubusercontent.com/$owner/$repo/$branch/$filePath"
                        ParsedModuleUrl.GitHubBlobManifest(owner, repo, branch, filePath, rawUrl)
                    } else {
                        null
                    }
                }
                "tree" -> {
                    if (segments.size >= 4) {
                        val branch = segments[3]
                        val sub = segments.drop(4).takeIf { it.isNotEmpty() }?.joinToString("/")
                        ParsedModuleUrl.GitHubTree(owner, repo, branch, sub)
                    } else {
                        ParsedModuleUrl.GitHubRepo(owner, repo)
                    }
                }
                "archive" -> if (pathNoTrailing.endsWith(".zip", ignoreCase = true)) {
                    ParsedModuleUrl.DirectZip(normalizedHttpsUrl)
                } else {
                    null
                }
                else -> null
            }
        }

        if (host == "gitlab.com" && segments.size >= 2) {
            val dashIdx = segments.indexOf("-")
            val repoSegments = (if (dashIdx >= 2) segments.subList(0, dashIdx) else segments).toMutableList()
            if (repoSegments.size >= 2) {
                val repo = repoSegments.removeAt(repoSegments.lastIndex).removeSuffix(".git").removeSuffix(".GIT")
                if (repo.isBlank()) return null
                val ownerPath = repoSegments.joinToString("/")
                if (dashIdx >= 2 && segments.size > dashIdx + 1) {
                    val action = segments[dashIdx + 1].lowercase()
                    return when (action) {
                        "raw" -> if (segments.size > dashIdx + 3 && pathNoTrailing.endsWith(".json", ignoreCase = true)) {
                            ParsedModuleUrl.DirectManifest(normalizedHttpsUrl)
                        } else {
                            null
                        }
                        "blob" -> if (segments.size > dashIdx + 3 && pathNoTrailing.endsWith(".json", ignoreCase = true)) {
                            val b = segments[dashIdx + 2]
                            val fp = segments.drop(dashIdx + 3).joinToString("/")
                            ParsedModuleUrl.DirectManifest("https://gitlab.com/$ownerPath/$repo/-/raw/$b/$fp")
                        } else {
                            null
                        }
                        "archive" -> if (pathNoTrailing.endsWith(".zip", ignoreCase = true)) {
                            ParsedModuleUrl.DirectZip(normalizedHttpsUrl)
                        } else {
                            null
                        }
                        "tree" -> if (segments.size > dashIdx + 2) {
                            ParsedModuleUrl.GitLabRepo(ownerPath, repo, segments.drop(dashIdx + 2).joinToString("/"))
                        } else {
                            ParsedModuleUrl.GitLabRepo(ownerPath, repo, null)
                        }
                        else -> ParsedModuleUrl.GitLabRepo(ownerPath, repo, null)
                    }
                }
                return ParsedModuleUrl.GitLabRepo(ownerPath, repo, null)
            }
        }

        if (host == "codeberg.org" && segments.size >= 2) {
            val owner = segments[0]
            val repo = segments[1].removeSuffix(".git").removeSuffix(".GIT")
            if (owner.isBlank() || repo.isBlank()) return null
            if (segments.size >= 3) {
                val section = segments[2].lowercase()
                if (section == "archive" || section == "releases") {
                    return if (pathNoTrailing.endsWith(".zip", ignoreCase = true)) {
                        ParsedModuleUrl.DirectZip(normalizedHttpsUrl)
                    } else {
                        null
                    }
                }
                if (section == "raw" && pathNoTrailing.endsWith(".json", ignoreCase = true)) {
                    return ParsedModuleUrl.DirectManifest(normalizedHttpsUrl)
                }
                if (section == "src" && segments.size >= 5 && segments[3].equals("branch", true)) {
                    if (segments.size >= 6 && pathNoTrailing.endsWith(".json", ignoreCase = true)) {
                        val b = segments[4]
                        val fp = segments.drop(5).joinToString("/")
                        return ParsedModuleUrl.DirectManifest("https://codeberg.org/$owner/$repo/raw/branch/$b/$fp")
                    }
                    return ParsedModuleUrl.CodebergRepo(owner, repo, segments[4])
                }
            }
            return ParsedModuleUrl.CodebergRepo(owner, repo, null)
        }

        if (pathNoTrailing.endsWith("/manifest.json", ignoreCase = true) ||
            pathNoTrailing.equals("manifest.json", ignoreCase = true) ||
            pathNoTrailing.endsWith("/module.json", ignoreCase = true) ||
            pathNoTrailing.equals("module.json", ignoreCase = true)
        ) {
            return ParsedModuleUrl.DirectManifest(normalizedHttpsUrl)
        }
        if (pathNoTrailing.endsWith(".zip", ignoreCase = true)) {
            return ParsedModuleUrl.DirectZip(normalizedHttpsUrl)
        }
        // Fallback: treat any HTTPS link as a direct zip candidate first, registry checks magic/content-type.
        return ParsedModuleUrl.DirectZip(normalizedHttpsUrl)
    }

    fun parseJsonObject(raw: String): JsonObject? = runCatching {
        JsonParser.parseString(raw)?.takeIf { it.isJsonObject }?.asJsonObject
    }.getOrNull()

    fun isLikelyPwaManifest(root: JsonObject): Boolean {
        val hasPwaKey = pwaOnlyKeys.any { root.has(it) }
        val hasModuleKey = moduleManifestKeys.any { root.has(it) }
        return hasPwaKey && !hasModuleKey
    }

    fun parseResources(root: JsonObject): List<String> = buildList {
        root.arrayOrNull("resources")?.forEach { el ->
            when {
                el.isJsonPrimitive -> el.asString.trim().lowercase().takeIf { it.isNotEmpty() }?.let(::add)
                el.isJsonObject -> el.asJsonObject.stringOrNull("name")?.lowercase()?.let(::add)
            }
        }
    }.distinct()

    fun inferCategory(root: JsonObject, resources: List<String>): KryptonModuleCategory {
        val explicit = root.stringOrNull("category")
        if (!explicit.isNullOrBlank()) return KryptonModuleCategory.parse(explicit)
        if (resources.any { it in setOf("lyrics", "lyric", "subtitle", "subtitles", "caption", "captions") } &&
            resources.none { it in setOf("stream", "search") }
        ) {
            return KryptonModuleCategory.SUBTITLES
        }
        if (resources.isNotEmpty() || root.has("url") || root.has("endpoints") || root.has("apiUrl")) {
            return KryptonModuleCategory.SOURCES
        }
        if (root.has("look") || root.has("theme") || root.has("colors") ||
            root.has("glass") || root.has("bar") || root.has("player") || root.has("pages")
        ) {
            return KryptonModuleCategory.LOOKS
        }
        return KryptonModuleCategory.TOOLS
    }

    fun resolveModuleVar(raw: String?, values: Map<String, String>): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        if (!trimmed.startsWith("$")) return trimmed
        val body = trimmed.substring(1)
        val sep = body.indexOf('|')
        val key = (if (sep >= 0) body.substring(0, sep) else body).trim()
        val fallback = if (sep >= 0) body.substring(sep + 1).trim().takeIf { it.isNotEmpty() } else null
        val bound = values[key]?.trim()?.takeIf { it.isNotEmpty() }
        return bound ?: fallback
    }

    fun matchesModuleCondition(condition: String?, values: Map<String, String>): Boolean =
        matchesModuleSettingCondition(condition, values)

    fun parseBool(raw: String?, default: Boolean? = null): Boolean? = when (raw?.trim()?.lowercase()) {
        "true", "1", "yes", "on" -> true
        "false", "0", "no", "off" -> false
        else -> default
    }

    private fun parseBool(raw: String?, default: Boolean): Boolean = parseBool(raw, default as Boolean?) ?: default

    fun parseSettings(root: JsonObject): List<KryptonModuleSetting> {
        val settingsArr = root.arrayOrNull("settings") ?: return emptyList()
        val groupMap = mutableMapOf<String, String>()
        val whenMap = mutableMapOf<String, String>()

        // Read Pearmochy/Mochi `pages[inSettings=true]` to preserve real section titles & `when` rules.
        root.arrayOrNull("pages")?.forEach { pageEl ->
            val page = pageEl.asObjOrNull() ?: return@forEach
            if (!page.boolOrFalse("inSettings")) return@forEach
            page.arrayOrNull("blocks")?.forEach { blockEl ->
                val block = blockEl.asObjOrNull() ?: return@forEach
                if (!block.stringOrNull("type").equals("settings", ignoreCase = true)) return@forEach
                val title = block.stringOrNull("title")
                block.arrayOrNull("keys")?.forEach { keyEl ->
                    when {
                        keyEl.isJsonPrimitive -> {
                            val k = keyEl.asString.trim()
                            if (k.isNotEmpty() && title != null) groupMap.putIfAbsent(k, title)
                        }
                        keyEl.isJsonObject -> {
                            val obj = keyEl.asJsonObject
                            val k = obj.stringOrNull("key") ?: return@forEach
                            if (title != null) groupMap.putIfAbsent(k, title)
                            obj.stringOrNull("when")?.let { whenMap.putIfAbsent(k, it) }
                        }
                    }
                }
            }
        }

        val out = mutableListOf<KryptonModuleSetting>()
        for (el in settingsArr) {
            val obj = el.asObjOrNull() ?: continue
            val key = obj.stringOrNull("key") ?: obj.stringOrNull("id") ?: continue
            val label = obj.stringOrNull("label") ?: obj.stringOrNull("name") ?: key
            val description = obj.stringOrNull("description")
            val explicitGroup = obj.stringOrNull("group") ?: obj.stringOrNull("section")
            val options = buildList {
                obj.arrayOrNull("options")?.forEach { optEl ->
                    when {
                        optEl.isJsonPrimitive -> {
                            val v = optEl.asString
                            add(KryptonModuleSettingOption(value = v, label = v))
                        }
                        optEl.isJsonObject -> {
                            val opt = optEl.asJsonObject
                            val v = opt.stringOrNull("value") ?: return@forEach
                            val l = opt.stringOrNull("label") ?: v
                            add(
                                KryptonModuleSettingOption(
                                    value = v,
                                    label = l,
                                    description = opt.stringOrNull("description"),
                                    look = opt.objOrNull("look").toStringMap(),
                                    glass = opt.objOrNull("glass").toStringMap(),
                                ),
                            )
                        }
                    }
                }
            }
            val rawDefault = obj.primitiveString("default") ?: ""
            val rawType = obj.stringOrNull("type")?.lowercase()
            val kind = when (rawType) {
                "toggle", "switch", "bool", "boolean" -> KryptonModuleSettingKind.TOGGLE
                "select", "list", "choice" -> KryptonModuleSettingKind.SELECT
                "slider", "range", "number" -> KryptonModuleSettingKind.SLIDER
                "text", "string", "input" -> KryptonModuleSettingKind.TEXT
                else -> when {
                    options.isNotEmpty() -> KryptonModuleSettingKind.SELECT
                    rawDefault.equals("true", true) || rawDefault.equals("false", true) -> KryptonModuleSettingKind.TOGGLE
                    obj.has("min") && obj.has("max") -> KryptonModuleSettingKind.SLIDER
                    else -> KryptonModuleSettingKind.TEXT
                }
            }
            out += KryptonModuleSetting(
                key = key,
                label = label,
                description = description,
                group = explicitGroup ?: groupMap[key],
                kind = kind,
                defaultValue = rawDefault.ifBlank {
                    when (kind) {
                        KryptonModuleSettingKind.TOGGLE -> "false"
                        KryptonModuleSettingKind.SELECT -> options.firstOrNull()?.value.orEmpty()
                        KryptonModuleSettingKind.SLIDER -> obj.floatOrNull("min")?.toString() ?: "0"
                        KryptonModuleSettingKind.TEXT -> ""
                    }
                },
                options = options,
                min = obj.floatOrNull("min"),
                max = obj.floatOrNull("max"),
                step = obj.floatOrNull("step"),
                whenCondition = obj.stringOrNull("when") ?: whenMap[key],
                lookOnTrue = obj.objOrNull("look").toStringMap(),
                glassOnTrue = obj.objOrNull("glass").toStringMap(),
            )
        }
        return out
    }

    fun parseTabIconPaths(root: JsonObject, resolveAsset: (String?) -> String?): Map<String, String> {
        val tabs = root.objOrNull("bar")?.arrayOrNull("tabs") ?: return emptyMap()
        val result = mutableMapOf<String, String>()
        for (el in tabs) {
            val tab = el.asObjOrNull() ?: continue
            val icon = resolveAsset(tab.stringOrNull("icon")) ?: continue
            val tabKey = tab.stringOrNull("tab")?.lowercase()
            val routeKey = tab.stringOrNull("route")?.lowercase()
            val pageKey = tab.stringOrNull("page")?.lowercase()
            when {
                tabKey == "home" -> result.putIfAbsent("home", icon)
                tabKey == "search" -> result.putIfAbsent("search", icon)
                tabKey == "explore" || routeKey == "explore" -> result.putIfAbsent("explore", icon)
                tabKey == "settings" || pageKey == "mochy" -> result.putIfAbsent("settings", icon)
            }
        }
        // Also support an explicit `images/tab-settings.png` if present.
        if ("settings" !in result) {
            resolveAsset("images/tab-settings.png")?.let { result["settings"] = it }
        }
        return result
    }

    fun JsonObject.objOrNull(key: String): JsonObject? {
        val el = get(key) ?: return null
        return if (el.isJsonObject) el.asJsonObject else null
    }

    fun JsonObject.arrayOrNull(key: String): JsonArray? {
        val el = get(key) ?: return null
        return if (el.isJsonArray) el.asJsonArray else null
    }

    fun JsonObject?.toStringMap(): Map<String, String> {
        if (this == null) return emptyMap()
        val out = linkedMapOf<String, String>()
        for ((k, v) in entrySet()) {
            when {
                v == null || v.isJsonNull -> Unit
                v.isJsonPrimitive -> out[k] = v.asString
            }
        }
        return out
    }

    fun JsonObject.stringOrNull(key: String): String? {
        val el = get(key) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return el.asString.trim().takeIf { it.isNotEmpty() }
    }

    fun JsonObject.primitiveString(key: String): String? {
        val el = get(key) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return el.asString
    }

    fun JsonObject.floatOrNull(key: String): Float? {
        val el = get(key) ?: return null
        if (el.isJsonNull || !el.isJsonPrimitive) return null
        return runCatching { el.asString.toFloat() }.getOrNull()
    }

    fun JsonObject.boolOrFalse(key: String): Boolean {
        val el = get(key) ?: return false
        if (el.isJsonNull || !el.isJsonPrimitive) return false
        return parseBool(el.asString, default = false)
    }

    private fun JsonElement?.asObjOrNull(): JsonObject? =
        if (this != null && isJsonObject) asJsonObject else null

    /**
     * Resolves all live Look tokens from a list of enabled Look modules sorted ascending by priority
     * (so the highest-priority enabled module wins every overlapping token).
     */
    fun resolveActiveLook(
        activeLooks: List<KryptonModuleEntry>,
        readShader: (KryptonModuleEntry, String) -> String?,
    ): KryptonActiveLook {
        if (activeLooks.isEmpty()) return KryptonActiveLook()

        var topId: String? = null
        var topName: String? = null
        var accent: Long? = null
        var bg: Long? = null
        var surface: Long? = null
        var ink: Long? = null
        var muted: Long? = null
        var line: Long? = null
        var pureBlack: Boolean? = null
        var cardCornerDp: Float? = null
        var switchOnArgb: Long? = null
        var switchShape: String? = null
        var glassEnabled = false
        var glassTintArgb: Long? = null
        var glassRimArgb: Long? = null
        var glassSheenAlpha: Float? = null
        var glassBlurDp: Float? = null
        var liquidness: Float? = null
        var glassButtons: Boolean? = null
        var glassMenus: Boolean? = null
        var glassTabs: Boolean? = null
        var barMaterial: String? = null
        var barPlace: String? = null
        var barLabels: String? = null
        val tabIcons = linkedMapOf<String, String>()
        var coverStyle: String? = null
        var progressiveBlur: Boolean? = null
        var elementBlur: Boolean? = null
        var blurEnabled: Boolean? = null
        var glassShader: String? = null
        var backdropShader: String? = null
        var fontPath: String? = null

        for (mod in activeLooks) {
            topId = mod.id
            topName = mod.name
            val values = mod.effectiveSettingValues()

            // Overlay active setting `look` and `glass` maps onto manifest defaults.
            val mergedLook = mod.rawLook.toMutableMap()
            val mergedGlass = mod.rawGlass.toMutableMap()
            for (s in mod.settings) {
                val cur = values[s.key] ?: s.defaultValue
                if (s.kind == KryptonModuleSettingKind.TOGGLE) {
                    if (parseBool(cur, default = false)) {
                        mergedLook.putAll(s.lookOnTrue)
                        mergedGlass.putAll(s.glassOnTrue)
                    } else if (s.key.equals("progressiveBlur", ignoreCase = true)) {
                        // Pearmochy sets enableProgressiveBlur="true" only when toggle is ON.
                        mergedLook["enableProgressiveBlur"] = "false"
                    }
                } else if (s.kind == KryptonModuleSettingKind.SELECT) {
                    val chosen = s.options.firstOrNull { it.value == cur }
                    if (chosen != null) {
                        mergedLook.putAll(chosen.look)
                        mergedGlass.putAll(chosen.glass)
                    }
                }
            }

            // Colors (dynamic SELECT/TOGGLE overrides take priority over static manifest literals).
            val rawAccent = resolveModuleVar(mergedLook["accentColor"], values)
                ?: resolveModuleVar(values["accent"], values)
                ?: resolveModuleVar(mod.rawThemeColors["accent"], values)
                ?: resolveModuleVar(mod.rawThemeColors["primary"], values)
                ?: mod.colors.accentHex
            parseModuleHexArgb(rawAccent)?.let { accent = it }

            val rawBg = resolveModuleVar(mod.rawThemeColors["background"], values) ?: mod.colors.backgroundHex
            parseModuleHexArgb(rawBg)?.let { bg = it }

            val rawSurface = resolveModuleVar(mod.rawThemeColors["surface"], values)
                ?: resolveModuleVar(mod.rawThemeColors["card"], values)
                ?: resolveModuleVar(mod.rawThemeSettings["card"], values)
                ?: mod.colors.surfaceHex
            parseModuleHexArgb(rawSurface)?.let { surface = it }

            val rawInk = resolveModuleVar(mod.rawThemeColors["ink"], values) ?: mod.colors.inkHex
            parseModuleHexArgb(rawInk)?.let { ink = it }

            val rawMuted = resolveModuleVar(mod.rawThemeColors["muted"], values) ?: mod.colors.mutedHex
            parseModuleHexArgb(rawMuted)?.let { muted = it }

            val rawLine = resolveModuleVar(mod.rawThemeColors["line"], values) ?: mod.colors.lineHex
            parseModuleHexArgb(rawLine)?.let { line = it }

            parseBool(mergedLook["pureBlack"], mod.colors.pureBlack)?.let { pureBlack = it }
            parseBool(mergedLook["blur"], null)?.let { blurEnabled = it }
            parseBool(mergedLook["elementBlur"], null)?.let { elementBlur = it }
            parseBool(mergedLook["enableProgressiveBlur"], null)?.let { progressiveBlur = it }

            // Theme settings (card corner radius).
            val cornerRaw = resolveModuleVar(mod.rawThemeSettings["corner"], values)
                ?: values["cardCorner"]
            cornerRaw?.toFloatOrNull()?.let { cardCornerDp = it.coerceIn(4f, 40f) }

            // Controls (switch accent & shape).
            resolveModuleVar(values["switchOn"], values)?.let { raw ->
                parseModuleHexArgb(raw)?.let { switchOnArgb = it }
            }
            values["switchShape"]?.trim()?.lowercase()?.takeIf { it in setOf("wide", "classic", "square") }?.let {
                switchShape = it
            }

            // Glass parameters (interpolating Pearmochy's blurRange=[26,5] via blurBy=$liquidness).
            val hasGlassSpec = mod.glassShaderFile != null ||
                mod.glassTintHex != null ||
                mod.glassBlurDp != null ||
                (mod.glassBlurRangeMin != null && mod.glassBlurRangeMax != null) ||
                parseBool(resolveModuleVar(mergedGlass["buttons"], values), null) == true ||
                parseBool(resolveModuleVar(mergedGlass["popups"], values), null) == true ||
                parseBool(resolveModuleVar(mergedGlass["tabs"], values), null) == true
            if (hasGlassSpec) {
                glassEnabled = true
            }
            values["liquidness"]?.toFloatOrNull()?.let { liquidness = it.coerceIn(0f, 1f) }
            val blurMin = mod.glassBlurRangeMin
            val blurMax = mod.glassBlurRangeMax
            val blurByKey = mod.glassBlurByKey
            val resolvedBlur = when {
                blurMin != null && blurMax != null && !blurByKey.isNullOrBlank() -> {
                    val t = (values[blurByKey]?.toFloatOrNull() ?: liquidness ?: 1f).coerceIn(0f, 1f)
                    blurMin + (blurMax - blurMin) * t
                }
                else -> mod.glassBlurDp
            }
            resolvedBlur?.let { glassBlurDp = it.coerceIn(0f, 40f) }
            parseModuleHexArgb(mod.glassTintHex)?.let { glassTintArgb = it }
            parseModuleHexArgb(mod.glassRimHex)?.let { glassRimArgb = it }
            mod.glassSheen?.let { glassSheenAlpha = it.coerceIn(0f, 1f) }

            parseBool(resolveModuleVar(mergedGlass["buttons"], values), null)?.let { glassButtons = it }
            parseBool(resolveModuleVar(mergedGlass["popups"], values), null)?.let { glassMenus = it }
            parseBool(resolveModuleVar(mergedGlass["tabs"], values), null)?.let { glassTabs = it }

            // Tab bar & player look options.
            values["barMaterial"]?.trim()?.lowercase()?.takeIf { it in setOf("glass", "dark", "tint", "clear") }?.let {
                barMaterial = it
            }
            values["barPlace"]?.trim()?.lowercase()?.takeIf { it in setOf("floating", "compact", "edge", "hidden") }?.let {
                barPlace = it
            }
            values["barLabels"]?.trim()?.lowercase()?.takeIf { it in setOf("always", "selected", "never") }?.let {
                barLabels = it
            }
            values["coverStyle"]?.trim()?.lowercase()?.takeIf { it in setOf("full", "card") }?.let {
                coverStyle = it
            }
            mod.tabIconPaths.forEach { (k, path) -> tabIcons[k] = path }

            // Shaders & font.
            mod.glassShaderFile?.let { path -> readShader(mod, path)?.let { glassShader = it } }
            mod.backdropShaderFile?.let { path -> readShader(mod, path)?.let { backdropShader = it } }
            mod.fontPath?.let { fontPath = it }
        }

        return KryptonActiveLook(
            moduleId = topId,
            moduleName = topName,
            accentColorArgb = accent,
            backgroundColorArgb = bg,
            surfaceColorArgb = surface,
            inkColorArgb = ink,
            mutedColorArgb = muted,
            lineColorArgb = line,
            pureBlack = pureBlack,
            cardCornerDp = cardCornerDp,
            switchOnColorArgb = switchOnArgb,
            switchShape = switchShape,
            glassEnabled = glassEnabled,
            glassTintColorArgb = glassTintArgb,
            glassRimColorArgb = glassRimArgb,
            glassSheenAlpha = glassSheenAlpha,
            glassBlurDp = glassBlurDp,
            liquidness = liquidness,
            glassButtons = glassButtons,
            glassMenus = glassMenus,
            glassTabs = glassTabs,
            barMaterial = barMaterial,
            barPlace = barPlace,
            barLabels = barLabels,
            tabIconPaths = tabIcons,
            coverStyle = coverStyle,
            progressiveBlur = progressiveBlur,
            elementBlur = elementBlur,
            blurEnabled = blurEnabled,
            glassShaderSource = glassShader,
            backdropShaderSource = backdropShader,
            fontPath = fontPath,
            activeCount = activeLooks.size,
        )
    }
}
