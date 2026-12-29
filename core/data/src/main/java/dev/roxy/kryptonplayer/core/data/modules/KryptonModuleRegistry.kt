// Zero-code-execution module registry & look pack importer inspired by Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.core.data.modules

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages Krypton Player's modular Look packs (`.kryptonmodule.zip` & `.mochyymodule.zip`)
 * and built-in capability modules with strict zero-code-execution sandboxing.
 */
@Singleton
class KryptonModuleRegistry @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val rootDir: File by lazy { File(context.filesDir, "krypton_modules").apply { mkdirs() } }
    private val registryFile: File by lazy { File(rootDir, "registry.json") }
    private val lock = Any()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val _entries = MutableStateFlow<List<KryptonModuleEntry>>(emptyList())
    val entries: StateFlow<List<KryptonModuleEntry>> = _entries.asStateFlow()

    private val _activeLook = MutableStateFlow(KryptonActiveLook())
    val activeLook: StateFlow<KryptonActiveLook> = _activeLook.asStateFlow()

    init {
        reloadFromDisk()
    }

    fun reloadFromDisk() {
        synchronized(lock) {
            val installed = readInstalledEntries()
            val builtInOverrides = readBuiltInOverrides()
            val merged = mergeWithBuiltIns(installed, builtInOverrides)
            _entries.value = merged
            _activeLook.value = computeActiveLook(merged)
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        synchronized(lock) {
            val current = _entries.value
            val target = current.firstOrNull { it.id == id } ?: return
            val nextPriority = if (enabled && target.isLookModule) {
                (current.maxOfOrNull { it.priority } ?: 0) + 1
            } else {
                target.priority
            }
            val updated = current.map { entry ->
                when {
                    entry.id == id -> entry.copy(enabled = enabled, priority = nextPriority)
                    // Keeping built-in look presets mutually exclusive avoids surprising color stacking.
                    enabled && target.isBuiltIn && target.isLookModule && entry.isBuiltIn && entry.isLookModule -> {
                        entry.copy(enabled = false)
                    }
                    else -> entry
                }
            }
            persist(updated)
            _entries.value = updated
            _activeLook.value = computeActiveLook(updated)
        }
    }

    fun raisePriority(id: String) {
        synchronized(lock) {
            val current = _entries.value
            val top = (current.maxOfOrNull { it.priority } ?: 0) + 1
            val updated = current.map { entry ->
                if (entry.id == id) entry.copy(priority = top, enabled = true) else entry
            }
            persist(updated)
            _entries.value = updated
            _activeLook.value = computeActiveLook(updated)
        }
    }

    fun remove(id: String): Boolean {
        synchronized(lock) {
            val target = _entries.value.firstOrNull { it.id == id } ?: return false
            if (target.isBuiltIn) return false
            val dir = ModuleZipGuard.resolveSafeChild(rootDir, ModuleZipGuard.sanitizeId(id))
            if (dir != null && dir.exists()) {
                dir.deleteRecursively()
            }
            val updated = _entries.value.filterNot { it.id == id }
            persist(updated)
            _entries.value = updated
            _activeLook.value = computeActiveLook(updated)
            return true
        }
    }

    fun readShaderSource(entry: KryptonModuleEntry, filePath: String): String? {
        if (entry.isBuiltIn) {
            return when (filePath) {
                BUILTIN_LIQUID_GLASS_SHADER -> BUILTIN_LUMINOUS_MESH_AGSL
                else -> null
            }
        }
        val file = File(filePath)
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull() ?: return null
        val fileCanonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (!fileCanonical.startsWith(rootCanonical + File.separator) || !file.isFile) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return if (ShaderSecurityGuard.validate(text) == null) text else null
    }

    suspend fun importFromUri(uri: Uri): KryptonModuleImportResult = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "module.zip"
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                importFromZipStream(
                    input = stream,
                    origin = KryptonModuleOrigin.FILE,
                    sourceUrl = null,
                    fallbackName = displayName,
                )
            } ?: KryptonModuleImportResult.Failure("Unable to open selected file")
        }.getOrElse { err ->
            KryptonModuleImportResult.Failure(err.message ?: "Failed to read module pack")
        }
    }

    /**
     * Supports direct HTTPS `.zip`/`.mochyymodule.zip`/`.kryptonmodule.zip` links
     * as well as GitHub repository URLs (`https://github.com/owner/repo`).
     */
    suspend fun importFromUrl(rawUrl: String): KryptonModuleImportResult = withContext(Dispatchers.IO) {
        val trimmed = rawUrl.trim()
        if (!ModuleUrlGuard.isSafeHttpsUrl(trimmed)) {
            return@withContext KryptonModuleImportResult.Failure("Only public HTTPS URLs are allowed")
        }
        val resolvedZipUrl = resolveGitHubReleaseZipUrl(trimmed)
            ?: return@withContext KryptonModuleImportResult.Failure(
                "No .kryptonmodule.zip or .mochyymodule.zip asset found at that link",
            )
        if (!ModuleUrlGuard.isSafeHttpsUrl(resolvedZipUrl)) {
            return@withContext KryptonModuleImportResult.Failure("Resolved download link failed security check")
        }
        val tempFile = File.createTempFile("krypton_mod_", ".zip", context.cacheDir)
        try {
            val req = Request.Builder()
                .url(resolvedZipUrl)
                .header("User-Agent", "KryptonPlayer-Modules/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext KryptonModuleImportResult.Failure("Download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: return@withContext KryptonModuleImportResult.Failure("Empty download response")
                var total = 0L
                body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buf)
                            if (read < 0) break
                            total += read
                            if (total > ModuleZipGuard.MAX_TOTAL_BYTES) {
                                return@withContext KryptonModuleImportResult.Failure("Module pack exceeds 24 MB limit")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                }
            }
            tempFile.inputStream().use { stream ->
                importFromZipStream(
                    input = stream,
                    origin = KryptonModuleOrigin.WEB,
                    sourceUrl = trimmed,
                    fallbackName = resolvedZipUrl.substringAfterLast('/').substringBefore('?'),
                )
            }
        } catch (e: Exception) {
            KryptonModuleImportResult.Failure(e.message ?: "Failed to download module pack")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun resolveGitHubReleaseZipUrl(url: String): String? {
        val ghMatch = Regex("""^https://github\.com/([^/]+)/([^/#?]+)(?:/.*)?$""").find(url)
            ?: return url
        val owner = ghMatch.groupValues[1]
        val repo = ghMatch.groupValues[2].removeSuffix(".git")
        if (url.contains("/releases/download/") && url.substringBefore('?').endsWith(".zip", ignoreCase = true)) {
            return url
        }
        val apiUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val req = Request.Builder()
            .url(apiUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "KryptonPlayer-Modules/1.0")
            .build()
        return runCatching {
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val json = JSONObject(resp.body?.string().orEmpty())
                val assets = json.optJSONArray("assets") ?: return null
                var fallbackZip: String? = null
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name").lowercase()
                    val dlUrl = asset.optString("browser_download_url")
                    if (dlUrl.isBlank()) continue
                    if (name.contains("kryptonmodule") || name.contains("mochyymodule")) {
                        return dlUrl
                    }
                    if (fallbackZip == null && name.endsWith(".zip")) {
                        fallbackZip = dlUrl
                    }
                }
                fallbackZip
            }
        }.getOrNull()
    }

    private fun importFromZipStream(
        input: InputStream,
        origin: KryptonModuleOrigin,
        sourceUrl: String?,
        fallbackName: String,
    ): KryptonModuleImportResult {
        val stagingDir = File.createTempFile("krypton_stage_", "", context.cacheDir).apply {
            delete()
            mkdirs()
        }
        return try {
            var entryCount = 0
            var totalBytes = 0L
            val extractedFiles = mutableListOf<String>()
            ZipInputStream(input.buffered()).use { zip ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val ze = zip.nextEntry ?: break
                    if (ze.isDirectory) continue
                    entryCount++
                    if (entryCount > ModuleZipGuard.MAX_ZIP_ENTRIES) {
                        return KryptonModuleImportResult.Failure("Pack has too many files (max ${ModuleZipGuard.MAX_ZIP_ENTRIES})")
                    }
                    val cleanName = ze.name.replace('\\', '/').trimStart('/')
                    if (!ModuleZipGuard.isSafeEntryName(cleanName)) {
                        return KryptonModuleImportResult.Failure("Refused unsafe or executable entry: $cleanName")
                    }
                    val outFile = ModuleZipGuard.resolveSafeChild(stagingDir, cleanName)
                        ?: return KryptonModuleImportResult.Failure("Invalid entry path: $cleanName")
                    outFile.parentFile?.mkdirs()
                    var entryBytes = 0L
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            val read = zip.read(buf)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            if (entryBytes > ModuleZipGuard.MAX_ENTRY_BYTES) {
                                return KryptonModuleImportResult.Failure("File exceeds 6 MB limit: $cleanName")
                            }
                            if (totalBytes > ModuleZipGuard.MAX_TOTAL_BYTES) {
                                return KryptonModuleImportResult.Failure("Extracted pack exceeds 24 MB limit")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                    extractedFiles += cleanName
                }
            }

            // Support both root manifest.json and single-folder wrapped packs (e.g. module/manifest.json).
            val manifestRel = extractedFiles.firstOrNull { it.equals("manifest.json", ignoreCase = true) }
                ?: extractedFiles.firstOrNull { it.endsWith("/manifest.json", ignoreCase = true) }
                ?: return KryptonModuleImportResult.Failure("Pack is missing manifest.json")
            val contentRoot = File(stagingDir, manifestRel).parentFile ?: stagingDir
            val manifestJson = runCatching {
                JSONObject(File(stagingDir, manifestRel).readText(Charsets.UTF_8))
            }.getOrElse {
                return KryptonModuleImportResult.Failure("manifest.json is not valid JSON")
            }

            val rawId = manifestJson.optString("id").ifBlank { fallbackName.substringBeforeLast('.') }
            val safeId = ModuleZipGuard.sanitizeId(rawId)
            val destDir = ModuleZipGuard.resolveSafeChild(rootDir, safeId)
                ?: return KryptonModuleImportResult.Failure("Invalid module ID")

            synchronized(lock) {
                if (destDir.exists()) destDir.deleteRecursively()
                destDir.mkdirs()
                contentRoot.copyRecursively(destDir, overwrite = true)

                val parsed = buildEntryFromManifest(
                    safeId = safeId,
                    manifest = manifestJson,
                    moduleDir = destDir,
                    origin = origin,
                    sourceUrl = sourceUrl,
                    priority = (_entries.value.maxOfOrNull { it.priority } ?: 0) + 1,
                )
                val existing = _entries.value.filterNot { it.id == parsed.entry.id }
                val updated = existing + parsed.entry
                persist(updated)
                _entries.value = updated
                _activeLook.value = computeActiveLook(updated)
                KryptonModuleImportResult.Success(parsed.entry, parsed.warnings)
            }
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private data class ParsedModule(val entry: KryptonModuleEntry, val warnings: List<String>)

    private fun buildEntryFromManifest(
        safeId: String,
        manifest: JSONObject,
        moduleDir: File,
        origin: KryptonModuleOrigin,
        sourceUrl: String?,
        priority: Int,
    ): ParsedModule {
        val warnings = mutableListOf<String>()
        val name = manifest.optString("name").ifBlank { safeId }
        val version = manifest.optString("version").ifBlank { "1.0.0" }
        val description = manifest.optString("description").ifBlank { "Imported module pack" }
        val author = manifest.optString("author").orEmpty()
        val category = KryptonModuleCategory.parse(manifest.optString("category"))
        val flairs = buildList {
            val arr = manifest.optJSONArray("flairs")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        // Parse both Krypton native colors{} and Mochy/Pearmochy look{}/theme.colors{} schemas.
        val lookObj = manifest.optJSONObject("look")
        val themeColors = manifest.optJSONObject("theme")?.optJSONObject("colors")
        val nativeColors = manifest.optJSONObject("colors")
        val colors = KryptonModuleColors(
            accentHex = firstNonBlank(
                nativeColors?.optString("accent"),
                lookObj?.optString("accentColor"),
                themeColors?.optString("accent")?.substringAfter('|'),
            ),
            backgroundHex = firstNonBlank(
                nativeColors?.optString("background"),
                themeColors?.optString("background"),
            ),
            surfaceHex = firstNonBlank(
                nativeColors?.optString("surface"),
                themeColors?.optString("surface"),
            ),
            inkHex = firstNonBlank(
                nativeColors?.optString("ink"),
                themeColors?.optString("ink"),
            ),
            mutedHex = firstNonBlank(
                nativeColors?.optString("muted"),
                themeColors?.optString("muted"),
            ),
            pureBlack = when {
                nativeColors != null && nativeColors.has("pureBlack") -> nativeColors.optBoolean("pureBlack")
                lookObj != null && lookObj.has("pureBlack") -> lookObj.optString("pureBlack").equals("true", true) || lookObj.optBoolean("pureBlack", false)
                else -> null
            },
        )

        val iconPath = resolveAssetFile(moduleDir, manifest.optString("icon"))
        val bannerPath = resolveAssetFile(moduleDir, manifest.optString("banner"))
        val fontPath = resolveAssetFile(
            moduleDir,
            manifest.optJSONObject("font")?.optString("regular"),
        )

        val shaderFiles = mutableListOf<String>()
        val shaderErrors = mutableMapOf<String, String>()
        val shaderDir = File(moduleDir, "shaders")
        if (shaderDir.isDirectory) {
            shaderDir.walkTopDown()
                .filter { it.isFile && (it.extension.equals("agsl", true) || it.extension.equals("sksl", true)) }
                .sortedBy { it.name }
                .forEach { file ->
                    val abs = file.absolutePath
                    shaderFiles += abs
                    val err = runCatching { ShaderSecurityGuard.validate(file.readText(Charsets.UTF_8)) }
                        .getOrElse { it.message ?: "Unreadable shader" }
                    if (err != null) {
                        shaderErrors[file.name] = err
                        warnings += "Shader ${file.name} blocked: $err"
                    }
                }
        }

        val glassDeclared = manifest.optJSONObject("glass")?.optString("shader")
        val glassShaderFile = resolveAssetFile(moduleDir, glassDeclared)
            ?: shaderFiles.firstOrNull { it.contains("glass", ignoreCase = true) }
        val backdropShaderFile = shaderFiles.firstOrNull {
            it.contains("mesh", ignoreCase = true) ||
                it.contains("backdrop", ignoreCase = true) ||
                it.contains("luminous", ignoreCase = true)
        }

        val endpoints = buildList {
            val epArr = manifest.optJSONArray("endpoints")
            if (epArr != null) {
                for (i in 0 until epArr.length()) {
                    epArr.optString(i).takeIf { ModuleUrlGuard.isSafeHttpsUrl(it) }?.let(::add)
                }
            }
            manifest.optString("apiUrl").takeIf { ModuleUrlGuard.isSafeHttpsUrl(it) }?.let(::add)
        }.distinct()

        val entry = KryptonModuleEntry(
            id = safeId,
            name = name,
            version = version,
            description = description,
            author = author,
            category = category,
            flairs = flairs.ifEmpty {
                buildList {
                    if (shaderFiles.isNotEmpty()) add("AGSL")
                    if (colors.accentHex != null) add("Theme")
                    if (endpoints.isNotEmpty()) add("HTTPS")
                }
            },
            origin = origin,
            enabled = true,
            priority = priority,
            addedAt = System.currentTimeMillis(),
            sourceUrl = sourceUrl,
            iconPath = iconPath,
            bannerPath = bannerPath,
            colors = colors,
            shaderFiles = shaderFiles,
            glassShaderFile = glassShaderFile,
            backdropShaderFile = backdropShaderFile,
            shaderValidationErrors = shaderErrors,
            fontPath = fontPath,
            endpoints = endpoints,
            isBuiltIn = false,
        )
        return ParsedModule(entry, warnings)
    }

    private fun resolveAssetFile(moduleDir: File, relative: String?): String? {
        val clean = relative?.trim()?.trimStart('/') ?: return null
        if (clean.isEmpty()) return null
        val file = ModuleZipGuard.resolveSafeChild(moduleDir, clean) ?: return null
        return file.takeIf { it.isFile }?.absolutePath
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() && !it.startsWith("$") }?.trim()

    private fun resolveDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun computeActiveLook(list: List<KryptonModuleEntry>): KryptonActiveLook {
        val activeLooks = list
            .filter { it.enabled && it.isLookModule }
            .sortedBy { it.priority }
        if (activeLooks.isEmpty()) return KryptonActiveLook()

        var topId: String? = null
        var topName: String? = null
        var accent: Long? = null
        var bg: Long? = null
        var surface: Long? = null
        var pureBlack: Boolean? = null
        var glassShader: String? = null
        var backdropShader: String? = null
        var fontPath: String? = null

        for (mod in activeLooks) {
            if (mod.id != BUILTIN_DEFAULT_LOOK_ID) {
                topId = mod.id
                topName = mod.name
            }
            parseModuleHexArgb(mod.colors.accentHex)?.let { accent = it }
            parseModuleHexArgb(mod.colors.backgroundHex)?.let { bg = it }
            parseModuleHexArgb(mod.colors.surfaceHex)?.let { surface = it }
            mod.colors.pureBlack?.let { pureBlack = it }
            mod.glassShaderFile?.let { path ->
                readShaderSource(mod, path)?.let { glassShader = it }
            }
            mod.backdropShaderFile?.let { path ->
                readShaderSource(mod, path)?.let { backdropShader = it }
            }
            mod.fontPath?.let { fontPath = it }
        }

        return KryptonActiveLook(
            moduleId = topId ?: activeLooks.last().id,
            moduleName = topName ?: activeLooks.last().name,
            accentColorArgb = accent,
            backgroundColorArgb = bg,
            surfaceColorArgb = surface,
            pureBlack = pureBlack,
            glassShaderSource = glassShader,
            backdropShaderSource = backdropShader,
            fontPath = fontPath,
            activeCount = activeLooks.size,
        )
    }

    private fun readInstalledEntries(): List<KryptonModuleEntry> {
        if (!registryFile.isFile) return emptyList()
        return runCatching {
            val root = JSONObject(registryFile.readText(Charsets.UTF_8))
            val arr = root.optJSONArray("installed") ?: JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(jsonToEntry(o))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun readBuiltInOverrides(): Map<String, Pair<Boolean, Int>> {
        if (!registryFile.isFile) return emptyMap()
        return runCatching {
            val root = JSONObject(registryFile.readText(Charsets.UTF_8))
            val obj = root.optJSONObject("builtInStates") ?: return emptyMap()
            buildMap {
                obj.keys().forEach { key ->
                    val st = obj.optJSONObject(key) ?: return@forEach
                    put(key, st.optBoolean("enabled", false) to st.optInt("priority", 0))
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun persist(all: List<KryptonModuleEntry>) {
        val installedArr = JSONArray()
        all.filterNot { it.isBuiltIn }.forEach { installedArr.put(entryToJson(it)) }
        val builtInObj = JSONObject()
        all.filter { it.isBuiltIn }.forEach { entry ->
            builtInObj.put(
                entry.id,
                JSONObject()
                    .put("enabled", entry.enabled)
                    .put("priority", entry.priority),
            )
        }
        val root = JSONObject()
            .put("version", 1)
            .put("installed", installedArr)
            .put("builtInStates", builtInObj)
        runCatching { registryFile.writeText(root.toString(2), Charsets.UTF_8) }
    }

    private fun entryToJson(e: KryptonModuleEntry): JSONObject = JSONObject().apply {
        put("id", e.id)
        put("name", e.name)
        put("version", e.version)
        put("description", e.description)
        put("author", e.author)
        put("category", e.category.wire)
        put("flairs", JSONArray(e.flairs))
        put("origin", e.origin.wire)
        put("enabled", e.enabled)
        put("priority", e.priority)
        put("addedAt", e.addedAt)
        put("sourceUrl", e.sourceUrl ?: JSONObject.NULL)
        put("iconPath", e.iconPath ?: JSONObject.NULL)
        put("bannerPath", e.bannerPath ?: JSONObject.NULL)
        put(
            "colors",
            JSONObject()
                .put("accentHex", e.colors.accentHex ?: JSONObject.NULL)
                .put("backgroundHex", e.colors.backgroundHex ?: JSONObject.NULL)
                .put("surfaceHex", e.colors.surfaceHex ?: JSONObject.NULL)
                .put("inkHex", e.colors.inkHex ?: JSONObject.NULL)
                .put("mutedHex", e.colors.mutedHex ?: JSONObject.NULL)
                .put("pureBlack", e.colors.pureBlack ?: JSONObject.NULL),
        )
        put("shaderFiles", JSONArray(e.shaderFiles))
        put("glassShaderFile", e.glassShaderFile ?: JSONObject.NULL)
        put("backdropShaderFile", e.backdropShaderFile ?: JSONObject.NULL)
        val errObj = JSONObject()
        e.shaderValidationErrors.forEach { (k, v) -> errObj.put(k, v) }
        put("shaderValidationErrors", errObj)
        put("fontPath", e.fontPath ?: JSONObject.NULL)
        put("endpoints", JSONArray(e.endpoints))
    }

    private fun jsonToEntry(o: JSONObject): KryptonModuleEntry {
        val c = o.optJSONObject("colors")
        val flairs = o.optJSONArray("flairs").toStringList()
        val shaderFiles = o.optJSONArray("shaderFiles").toStringList()
        val endpoints = o.optJSONArray("endpoints").toStringList()
        val errObj = o.optJSONObject("shaderValidationErrors")
        val errs = buildMap {
            errObj?.keys()?.forEach { k -> put(k, errObj.optString(k)) }
        }
        return KryptonModuleEntry(
            id = o.optString("id"),
            name = o.optString("name"),
            version = o.optString("version", "1.0.0"),
            description = o.optString("description"),
            author = o.optString("author"),
            category = KryptonModuleCategory.parse(o.optString("category")),
            flairs = flairs,
            origin = KryptonModuleOrigin.parse(o.optString("origin")),
            enabled = o.optBoolean("enabled", false),
            priority = o.optInt("priority", 0),
            addedAt = o.optLong("addedAt", 0L),
            sourceUrl = o.optNullableString("sourceUrl"),
            iconPath = o.optNullableString("iconPath"),
            bannerPath = o.optNullableString("bannerPath"),
            colors = KryptonModuleColors(
                accentHex = c?.optNullableString("accentHex"),
                backgroundHex = c?.optNullableString("backgroundHex"),
                surfaceHex = c?.optNullableString("surfaceHex"),
                inkHex = c?.optNullableString("inkHex"),
                mutedHex = c?.optNullableString("mutedHex"),
                pureBlack = if (c != null && c.has("pureBlack") && !c.isNull("pureBlack")) c.optBoolean("pureBlack") else null,
            ),
            shaderFiles = shaderFiles,
            glassShaderFile = o.optNullableString("glassShaderFile"),
            backdropShaderFile = o.optNullableString("backdropShaderFile"),
            shaderValidationErrors = errs,
            fontPath = o.optNullableString("fontPath"),
            endpoints = endpoints,
            isBuiltIn = false,
        )
    }

    private fun JSONObject.optNullableString(key: String): String? =
        if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return buildList {
            for (i in 0 until length()) {
                optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }

    private fun mergeWithBuiltIns(
        installed: List<KryptonModuleEntry>,
        overrides: Map<String, Pair<Boolean, Int>>,
    ): List<KryptonModuleEntry> {
        val builtIns = defaultBuiltInModules().map { entry ->
            val ov = overrides[entry.id]
            if (ov != null) entry.copy(enabled = ov.first, priority = ov.second) else entry
        }
        return (builtIns + installed).sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
    }

    private fun defaultBuiltInModules(): List<KryptonModuleEntry> = listOf(
        KryptonModuleEntry(
            id = BUILTIN_DEFAULT_LOOK_ID,
            name = "Krypton Obsidian",
            version = "1.0.0",
            description = "Default pure-black AMOLED surface tokens and neutral dock glass.",
            author = "Krypton Player",
            category = KryptonModuleCategory.LOOKS,
            flairs = listOf("AMOLED", "Default"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = true,
            priority = 1,
            colors = KryptonModuleColors(pureBlack = true),
            isBuiltIn = true,
        ),
        KryptonModuleEntry(
            id = "builtin_luminous_glass",
            name = "Luminous Mesh Glass",
            version = "1.0.0",
            description = "Adds a soft AGSL luminous mesh backdrop (API 33+) with smooth Compose fallback on Android 11/12.",
            author = "Krypton Player",
            category = KryptonModuleCategory.LOOKS,
            flairs = listOf("Liquid Glass", "AGSL", "Safe Fallback"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = false,
            priority = 0,
            colors = KryptonModuleColors(accentHex = "#26E6A8", pureBlack = true),
            shaderFiles = listOf(BUILTIN_LIQUID_GLASS_SHADER),
            backdropShaderFile = BUILTIN_LIQUID_GLASS_SHADER,
            isBuiltIn = true,
        ),
        KryptonModuleEntry(
            id = "builtin_network_extractors",
            name = "Network Stream Extractors",
            version = "9.0.0",
            description = "Dynamic host aliases, parallel mirror racing, WebView sniffer, M3U & Open-Dir parsers.",
            author = "Krypton Player",
            category = KryptonModuleCategory.SOURCES,
            flairs = listOf("HTTPS", "Room v9"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = true,
            priority = 10,
            isBuiltIn = true,
        ),
        KryptonModuleEntry(
            id = "builtin_tdlib_cloud",
            name = "Telegram Cloud (TDLib)",
            version = "1.0.0",
            description = "Direct MTProto streaming proxy and Watch Party media source.",
            author = "Krypton Player",
            category = KryptonModuleCategory.SOURCES,
            flairs = listOf("MTProto", "Watch Party"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = true,
            priority = 9,
            isBuiltIn = true,
        ),
        KryptonModuleEntry(
            id = "builtin_subtitles_core",
            name = "Embedded ASS & Online Subtitles",
            version = "1.0.0",
            description = "Full libass rendering plus sibling .srt/.vtt and external URL subtitle loading.",
            author = "Krypton Player",
            category = KryptonModuleCategory.SUBTITLES,
            flairs = listOf("ASS/SSA", "SRT/VTT"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = true,
            priority = 10,
            isBuiltIn = true,
        ),
        KryptonModuleEntry(
            id = "builtin_shader_sandbox",
            name = "Shader & Pack Sandbox",
            version = "1.0.0",
            description = "Zero-code-execution guard for .kryptonmodule.zip & .mochyymodule.zip shader packs.",
            author = "Krypton Player",
            category = KryptonModuleCategory.TOOLS,
            flairs = listOf("Security", "64 KB Cap"),
            origin = KryptonModuleOrigin.BUILT_IN,
            enabled = true,
            priority = 10,
            isBuiltIn = true,
        ),
    )

    companion object {
        const val BUILTIN_DEFAULT_LOOK_ID = "builtin_krypton_obsidian"
        const val BUILTIN_LIQUID_GLASS_SHADER = "builtin://luminous_mesh.agsl"

        private val BUILTIN_LUMINOUS_MESH_AGSL = """
            uniform float2 size;
            uniform float time;
            layout(color) uniform half4 primaryColor;
            layout(color) uniform half4 secondaryColor;

            half4 main(float2 p) {
                float2 uv = p / max(size, float2(1.0, 1.0));
                float t = time * 0.25;
                float2 a0 = float2(0.20 + 0.14 * sin(t * 0.9), 0.28 + 0.16 * cos(t * 0.7));
                float2 a1 = float2(0.80 + 0.12 * cos(t * 0.8), 0.68 + 0.16 * sin(t * 1.1));
                float b0 = smoothstep(0.85, 0.0, distance(uv, a0));
                float b1 = smoothstep(0.80, 0.0, distance(uv, a1));
                float3 base = float3(0.03, 0.035, 0.045);
                float3 col = base + float3(primaryColor.rgb) * b0 * 0.22 + float3(secondaryColor.rgb) * b1 * 0.16;
                return half4(clamp(col, 0.0, 1.0), 1.0);
            }
        """.trimIndent()
    }
}
