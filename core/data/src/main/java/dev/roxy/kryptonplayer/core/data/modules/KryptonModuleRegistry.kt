// Zero-code-execution module registry & look pack importer inspired by Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.core.data.modules

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.arrayOrNull
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.boolOrFalse
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.floatOrNull
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.objOrNull
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.stringOrNull
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleManifestParser.toStringMap
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Manages Krypton Player's modular Look packs (`.kryptonmodule.zip`, `.mochyymodule.zip`,
 * GitHub repos / releases, and direct HTTPS `manifest.json` links) with strict zero-code-execution sandboxing.
 * No fake predefined modules are bundled — only real modules imported by the user appear here.
 */
@Singleton
class KryptonModuleRegistry @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val rootDir: File by lazy { File(context.filesDir, "krypton_modules").apply { mkdirs() } }
    private val registryFile: File by lazy { File(rootDir, "registry.json") }
    private val stagingRootDir: File by lazy { File(context.cacheDir, "krypton_module_staging").apply { mkdirs() } }
    private val lock = Any()
    private val persistLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gson: Gson by lazy { GsonBuilder().setPrettyPrinting().create() }

    private data class StagedImport(
        val id: String,
        val stageWrapper: File,
        val contentRoot: File,
        val manifestJson: JsonObject,
        val origin: KryptonModuleOrigin,
        val sourceUrl: String?,
        val manifestSourceKind: String,
        val preview: KryptonModulePreview,
        val warnings: List<String>,
    )

    private val stagedImports = LinkedHashMap<String, StagedImport>()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val reqUrl = chain.request().url.toString()
                if (!ModuleUrlGuard.isSafeHttpsUrl(reqUrl, resolveDns = true)) {
                    throw java.io.IOException("Blocked unsafe redirect target")
                }
                chain.proceed(chain.request())
            }
            .build()
    }

    private val _entries = MutableStateFlow<List<KryptonModuleEntry>>(emptyList())
    val entries: StateFlow<List<KryptonModuleEntry>> = _entries.asStateFlow()

    private val _activeLook = MutableStateFlow(KryptonActiveLook())
    val activeLook: StateFlow<KryptonActiveLook> = _activeLook.asStateFlow()

    init {
        ioScope.launch {
            runCatching { stagingRootDir.listFiles()?.forEach { it.deleteRecursively() } }
            reloadFromDisk()
        }
    }

    fun reloadFromDisk() {
        synchronized(lock) {
            val installed = readInstalledEntries()
                .sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
            _entries.value = installed
            _activeLook.value = computeActiveLook(installed)
        }
    }

    private fun persistAndRefreshAsync() {
        ioScope.launch {
            synchronized(persistLock) {
                val latest = synchronized(lock) { _entries.value }
                persist(latest)
                _activeLook.value = computeActiveLook(latest)
            }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        val changed = synchronized(lock) {
            val current = _entries.value
            val target = current.firstOrNull { it.id == id } ?: return
            if (target.enabled == enabled) return
            val nextPriority = if (enabled && target.isLookModule) {
                (current.maxOfOrNull { it.priority } ?: 0) + 1
            } else {
                target.priority
            }
            val updated = current.map { entry ->
                if (entry.id == id) entry.copy(enabled = enabled, priority = nextPriority) else entry
            }.sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun raisePriority(id: String) {
        val changed = synchronized(lock) {
            val current = _entries.value
            if (current.none { it.id == id }) return
            val top = (current.maxOfOrNull { it.priority } ?: 0) + 1
            val updated = current.map { entry ->
                if (entry.id == id) entry.copy(priority = top, enabled = true) else entry
            }.sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun setSettingValue(moduleId: String, key: String, value: String) {
        val changed = synchronized(lock) {
            val current = _entries.value
            val target = current.firstOrNull { it.id == moduleId } ?: return
            if (target.settingValues[key] == value) return
            val updated = current.map { entry ->
                if (entry.id == moduleId) {
                    entry.copy(settingValues = entry.settingValues + (key to value))
                } else {
                    entry
                }
            }
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun resetSettings(moduleId: String) {
        val changed = synchronized(lock) {
            val current = _entries.value
            val target = current.firstOrNull { it.id == moduleId } ?: return
            if (target.settingValues.isEmpty()) return
            val updated = current.map { entry ->
                if (entry.id == moduleId) entry.copy(settingValues = emptyMap()) else entry
            }
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun selectBackdropShader(moduleId: String, shaderPath: String) {
        val changed = synchronized(lock) {
            val current = _entries.value
            val target = current.firstOrNull { it.id == moduleId } ?: return
            if (shaderPath !in target.backdropShaderFiles || target.backdropShaderFile == shaderPath) return
            val updated = current.map { entry ->
                if (entry.id == moduleId) entry.copy(backdropShaderFile = shaderPath) else entry
            }
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun updateOrder(category: KryptonModuleCategory, orderedIds: List<String>) {
        val changed = synchronized(lock) {
            val current = _entries.value
            val rankMap = orderedIds.withIndex().associate { (index, id) -> id to (orderedIds.size - index) }
            if (current.none { it.category == category && it.id in rankMap }) return
            val updated = current.map { entry ->
                if (entry.category == category && entry.id in rankMap) {
                    entry.copy(priority = rankMap[entry.id] ?: entry.priority)
                } else {
                    entry
                }
            }.sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
            _entries.value = updated
            true
        }
        if (changed) persistAndRefreshAsync()
    }

    fun remove(id: String): Boolean {
        val removed = synchronized(lock) {
            val current = _entries.value
            if (current.none { it.id == id }) return false
            _entries.value = current.filterNot { it.id == id }
            true
        }
        if (removed) {
            ioScope.launch {
                synchronized(persistLock) {
                    val dir = ModuleZipGuard.resolveSafeChild(rootDir, ModuleZipGuard.sanitizeId(id))
                    if (dir != null && dir.exists()) {
                        runCatching { dir.deleteRecursively() }
                    }
                    val latest = synchronized(lock) { _entries.value }
                    persist(latest)
                    _activeLook.value = computeActiveLook(latest)
                }
            }
        }
        return removed
    }

    fun readShaderSource(entry: KryptonModuleEntry, filePath: String): String? {
        val file = File(filePath)
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrNull() ?: return null
        val fileCanonical = runCatching { file.canonicalPath }.getOrNull() ?: return null
        if (!fileCanonical.startsWith(rootCanonical + File.separator) || !file.isFile) return null
        val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return if (ShaderSecurityGuard.validate(text) == null) text else null
    }

    /** Stage and inspect a selected local `.zip` pack or standalone `manifest.json` without installing yet. */
    suspend fun checkFromUri(uri: Uri): KryptonModuleCheckResult = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri) ?: "module.zip"
        val tempFile = File.createTempFile("krypton_pick_", ".bin", stagingRootDir)
        var stageWrapper: File? = null
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: return@withContext KryptonModuleCheckResult.Failure("Unable to open selected file")
            stream.use { input -> copyLimited(input, tempFile, ModuleZipGuard.MAX_TOTAL_BYTES) }
                ?: return@withContext KryptonModuleCheckResult.Failure("Module file exceeds 24 MB limit")
            if (isMochyPackFile(tempFile)) {
                return@withContext KryptonModuleCheckResult.Failure(
                    "Binary .mochypck packs contain compiled code and aren't supported in Krypton's zero-code sandbox. Import a .zip module or manifest.json instead.",
                )
            }
            if (!isZipFile(tempFile)) {
                val maybeJson = if (tempFile.length() <= ModuleUrlGuard.MAX_MANIFEST_BYTES) {
                    runCatching { tempFile.readText(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n') }.getOrNull()
                } else {
                    null
                }
                if (maybeJson != null && maybeJson.startsWith("{")) {
                    val json = KryptonModuleManifestParser.parseJsonObject(maybeJson)
                        ?: return@withContext KryptonModuleCheckResult.Failure("Selected JSON file isn't valid JSON")
                    val validationError = validateManifestObject(json)
                    if (validationError != null) {
                        return@withContext KryptonModuleCheckResult.Failure(validationError)
                    }
                    val stageId = UUID.randomUUID().toString()
                    stageWrapper = File(stagingRootDir, stageId).apply { mkdirs() }
                    val contentRoot = File(stageWrapper, "content").apply { mkdirs() }
                    File(contentRoot, "manifest.json").writeText(maybeJson, Charsets.UTF_8)
                    return@withContext registerStaged(
                        stageId = stageId,
                        stageWrapper = stageWrapper,
                        contentRoot = contentRoot,
                        manifestJson = json,
                        origin = KryptonModuleOrigin.FILE,
                        sourceUrl = null,
                        sourceLabel = displayName,
                        fallbackName = json.stringOrNull("name") ?: displayName.substringBeforeLast('.'),
                        manifestSourceKind = "manifest_json",
                    )
                }
                return@withContext KryptonModuleCheckResult.Failure(
                    "That file isn't a valid .zip module pack or manifest.json",
                )
            }
            stageZipFile(
                zipFile = tempFile,
                origin = KryptonModuleOrigin.FILE,
                sourceUrl = null,
                sourceLabel = displayName,
                fallbackName = displayName,
            )
        } catch (e: Exception) {
            runCatching { stageWrapper?.deleteRecursively() }
            KryptonModuleCheckResult.Failure(e.message ?: "Failed to read module pack")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun validateManifestObject(json: JsonObject): String? {
        if (KryptonModuleManifestParser.isLikelyPwaManifest(json)) {
            return "That file is a website manifest, not a Krypton/Mochy module"
        }
        if (json.stringOrNull("name").isNullOrBlank() && json.stringOrNull("id").isNullOrBlank()) {
            return "manifest.json is missing both \"id\" and \"name\""
        }
        if (!json.stringOrNull("code").isNullOrBlank()) {
            return "Compiled code modules (\"code\": APK) aren't supported in Krypton's zero-code sandbox."
        }
        return null
    }

    /** Probes an HTTPS module endpoint with coroutine-safe cancellation and HEAD->GET fallback. */
    suspend fun probeEndpoint(rawUrl: String): KryptonEndpointProbeResult = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!ModuleUrlGuard.isSafeHttpsUrl(url, resolveDns = true)) {
            return@withContext KryptonEndpointProbeResult.Failed("Unsafe or non-HTTPS endpoint")
        }
        val startMs = System.currentTimeMillis()
        val headReq = Request.Builder()
            .url(url)
            .head()
            .header("User-Agent", "KryptonPlayer-Modules/1.0")
            .build()
        val headResult = executeCancellable(headReq, startMs)
        if (headResult is KryptonEndpointProbeResult.Ok && headResult.code == 405) {
            val getReq = Request.Builder()
                .url(url)
                .get()
                .header("User-Agent", "KryptonPlayer-Modules/1.0")
                .build()
            executeCancellable(getReq, startMs)
        } else {
            headResult
        }
    }

    private suspend fun executeCancellable(request: Request, startMs: Long): KryptonEndpointProbeResult =
        suspendCancellableCoroutine { cont ->
            val call = httpClient.newCall(request)
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: java.io.IOException) {
                    if (cont.isActive) {
                        cont.resume(KryptonEndpointProbeResult.Failed(e.message ?: "Connection failed"))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        val result = if (resp.isSuccessful || resp.code in setOf(401, 403, 405)) {
                            KryptonEndpointProbeResult.Ok(resp.code, elapsed)
                        } else {
                            KryptonEndpointProbeResult.Failed("HTTP ${resp.code} (${elapsed} ms)")
                        }
                        if (cont.isActive) cont.resume(result)
                    }
                }
            })
        }

    /** Direct import helper kept for callers that don't use the preview step. */
    suspend fun importFromUri(uri: Uri): KryptonModuleImportResult = when (val check = checkFromUri(uri)) {
        is KryptonModuleCheckResult.Ready -> commitPendingImport(check.preview.stagingId, enableAfterAdd = true)
        is KryptonModuleCheckResult.Failure -> KryptonModuleImportResult.Failure(check.reason)
    }

    /**
     * Stage and inspect a remote module from ANY supported HTTPS link:
     * - GitHub repo (`https://github.com/owner/repo`, with or without `.git` or `https://`)
     * - GitHub release page (`/releases/latest`, `/releases/tag/vX.Y.Z`) or release zip asset
     * - GitHub source archive fallback (`/tree/<branch>` or repo default branch) when no release asset exists
     * - GitHub blob URL to `manifest.json` (`raw.githubusercontent.com`)
     * - Direct HTTPS `.zip` / `.kryptonmodule.zip` / `.mochyymodule.zip` / `manifest.json` URL
     */
    suspend fun checkFromUrl(rawUrl: String): KryptonModuleCheckResult = withContext(Dispatchers.IO) {
        val normalized = KryptonModuleManifestParser.normalizeModuleUrl(rawUrl)
            ?: return@withContext KryptonModuleCheckResult.Failure(
                "Enter a valid HTTPS link (e.g. https://github.com/owner/repo)",
            )
        if (!ModuleUrlGuard.isSafeHttpsUrl(normalized, resolveDns = true)) {
            return@withContext KryptonModuleCheckResult.Failure("Only public HTTPS URLs are allowed")
        }
        val parsed = KryptonModuleManifestParser.parseModuleUrl(normalized)
            ?: return@withContext KryptonModuleCheckResult.Failure(
                "That GitHub link isn't a repository, release, or manifest.json file",
            )

        when (parsed) {
            is ParsedModuleUrl.GitHubBlobManifest -> checkRemoteManifest(parsed.rawUrl, normalized, "github.com/${parsed.owner}/${parsed.repo}")
            is ParsedModuleUrl.DirectManifest -> checkRemoteManifest(parsed.url, normalized, hostOf(parsed.url))
            is ParsedModuleUrl.GitHubDirectAsset -> downloadAndStageZip(parsed.url, normalized, hostOf(parsed.url), subPath = null)
            is ParsedModuleUrl.DirectZip -> downloadAndStageZipOrManifest(parsed.url, normalized)
            is ParsedModuleUrl.GitHubReleaseTag -> resolveAndDownloadGitHub(
                owner = parsed.owner,
                repo = parsed.repo,
                tag = parsed.tag,
                branch = null,
                subPath = null,
                sourceUrl = normalized,
            )
            is ParsedModuleUrl.GitHubTree -> resolveAndDownloadGitHub(
                owner = parsed.owner,
                repo = parsed.repo,
                tag = null,
                branch = parsed.branch,
                subPath = parsed.subPath,
                sourceUrl = normalized,
            )
            is ParsedModuleUrl.GitHubRepo -> resolveAndDownloadGitHub(
                owner = parsed.owner,
                repo = parsed.repo,
                tag = null,
                branch = null,
                subPath = null,
                sourceUrl = normalized,
            )
            is ParsedModuleUrl.GitLabRepo -> resolveAndDownloadGitLab(
                ownerPath = parsed.ownerPath,
                repo = parsed.repo,
                branch = parsed.branch,
                sourceUrl = normalized,
            )
            is ParsedModuleUrl.CodebergRepo -> resolveAndDownloadCodeberg(
                owner = parsed.owner,
                repo = parsed.repo,
                branch = parsed.branch,
                sourceUrl = normalized,
            )
        }
    }

    suspend fun importFromUrl(rawUrl: String): KryptonModuleImportResult = when (val check = checkFromUrl(rawUrl)) {
        is KryptonModuleCheckResult.Ready -> commitPendingImport(check.preview.stagingId, enableAfterAdd = true)
        is KryptonModuleCheckResult.Failure -> KryptonModuleImportResult.Failure(check.reason)
    }

    suspend fun commitPendingImport(
        stagingId: String,
        enableAfterAdd: Boolean = true,
    ): KryptonModuleImportResult = withContext(Dispatchers.IO) {
        val staged = synchronized(lock) { stagedImports.remove(stagingId) }
            ?: return@withContext KryptonModuleImportResult.Failure("Staged module expired — please check the link again")
        try {
            val safeId = staged.preview.id
            val destDir = ModuleZipGuard.resolveSafeChild(rootDir, safeId)
                ?: return@withContext KryptonModuleImportResult.Failure("Invalid module ID")
            synchronized(persistLock) {
                synchronized(lock) {
                val previous = _entries.value.firstOrNull { it.id == safeId }
                // Atomic swap via sibling temp & backup directories so a failed copy never wipes an existing module.
                val tmpDir = File(rootDir, ".tmp_${safeId}_${System.nanoTime()}")
                val bakDir = File(rootDir, ".bak_${safeId}_${System.nanoTime()}")
                try {
                    tmpDir.mkdirs()
                    staged.contentRoot.copyRecursively(tmpDir, overwrite = true)
                    val hadOld = destDir.exists()
                    if (hadOld && !destDir.renameTo(bakDir)) {
                        tmpDir.deleteRecursively()
                        return@withContext KryptonModuleImportResult.Failure("Couldn't replace existing module files")
                    }
                    if (!tmpDir.renameTo(destDir)) {
                        if (hadOld) bakDir.renameTo(destDir)
                        tmpDir.deleteRecursively()
                        return@withContext KryptonModuleImportResult.Failure("Couldn't finalize module installation")
                    }
                    if (bakDir.exists()) runCatching { bakDir.deleteRecursively() }
                } catch (e: Exception) {
                    runCatching { tmpDir.deleteRecursively() }
                    if (bakDir.exists() && !destDir.exists()) {
                        runCatching { bakDir.renameTo(destDir) }
                    }
                    return@withContext KryptonModuleImportResult.Failure(e.message ?: "Failed to copy module files")
                }

                val parsed = buildEntryFromManifest(
                    safeId = safeId,
                    manifest = staged.manifestJson,
                    moduleDir = destDir,
                    origin = staged.origin,
                    sourceUrl = staged.sourceUrl ?: previous?.sourceUrl,
                    priority = if (enableAfterAdd) {
                        (_entries.value.maxOfOrNull { it.priority } ?: 0) + 1
                    } else {
                        previous?.priority ?: 0
                    },
                    enabled = enableAfterAdd,
                    previousSettingValues = previous?.settingValues.orEmpty(),
                    manifestSourceKind = staged.manifestSourceKind,
                )
                val existing = _entries.value.filterNot { it.id == parsed.entry.id }
                val updated = (existing + parsed.entry)
                    .sortedWith(compareByDescending<KryptonModuleEntry> { it.enabled }.thenByDescending { it.priority })
                persist(updated)
                _entries.value = updated
                _activeLook.value = computeActiveLook(updated)
                KryptonModuleImportResult.Success(parsed.entry, parsed.warnings)
                }
            }
        } catch (e: Exception) {
            KryptonModuleImportResult.Failure(e.message ?: "Failed to install module")
        } finally {
            runCatching { staged.stageWrapper.deleteRecursively() }
        }
    }

    fun cancelPendingImport(stagingId: String) {
        val staged = synchronized(lock) { stagedImports.remove(stagingId) } ?: return
        runCatching { staged.stageWrapper.deleteRecursively() }
    }

    private fun resolveAndDownloadGitHub(
        owner: String,
        repo: String,
        tag: String?,
        branch: String?,
        subPath: String?,
        sourceUrl: String,
    ): KryptonModuleCheckResult {
        // 1. Prefer an attached release zip asset (matching Mochi Music's GitHubReleases.kt flow).
        if (branch == null) {
            val releaseCandidate = findGitHubReleaseAsset(owner, repo, tag)
            if (releaseCandidate != null) {
                val label = "github.com/$owner/$repo · ${releaseCandidate.second}"
                return downloadAndStageZip(releaseCandidate.first, sourceUrl, label, subPath = null)
            }
        }

        // 2. Fallback to GitHub repository source archive (handles repos without releases or /tree/<branch> links).
        val resolvedBranch = branch ?: fetchGitHubDefaultBranch(owner, repo)
            ?: return KryptonModuleCheckResult.Failure(
                "Couldn't find a release or branch for github.com/$owner/$repo. Check the URL and your connection.",
            )
        val archiveUrl = "https://codeload.github.com/$owner/$repo/zip/refs/heads/$resolvedBranch"
        val label = if (!subPath.isNullOrBlank()) {
            "github.com/$owner/$repo ($resolvedBranch/$subPath)"
        } else {
            "github.com/$owner/$repo ($resolvedBranch)"
        }
        return downloadAndStageZip(archiveUrl, sourceUrl, label, subPath = subPath)
    }

    private fun resolveAndDownloadGitLab(
        ownerPath: String,
        repo: String,
        branch: String?,
        sourceUrl: String,
    ): KryptonModuleCheckResult {
        val candidates = if (!branch.isNullOrBlank()) listOf(branch) else listOf("main", "master")
        var lastResult: KryptonModuleCheckResult = KryptonModuleCheckResult.Failure("Couldn't download archive from gitlab.com/$ownerPath/$repo")
        for (b in candidates) {
            val url = "https://gitlab.com/$ownerPath/$repo/-/archive/$b/$repo-$b.zip"
            val result = downloadAndStageZip(url, sourceUrl, "gitlab.com/$ownerPath/$repo ($b)", subPath = null)
            if (result is KryptonModuleCheckResult.Ready) return result
            lastResult = result
        }
        return lastResult
    }

    private fun resolveAndDownloadCodeberg(
        owner: String,
        repo: String,
        branch: String?,
        sourceUrl: String,
    ): KryptonModuleCheckResult {
        val candidates = if (!branch.isNullOrBlank()) listOf(branch) else listOf("main", "master")
        var lastResult: KryptonModuleCheckResult = KryptonModuleCheckResult.Failure("Couldn't download archive from codeberg.org/$owner/$repo")
        for (b in candidates) {
            val url = "https://codeberg.org/$owner/$repo/archive/$b.zip"
            val result = downloadAndStageZip(url, sourceUrl, "codeberg.org/$owner/$repo ($b)", subPath = null)
            if (result is KryptonModuleCheckResult.Ready) return result
            lastResult = result
        }
        return lastResult
    }

    private fun findGitHubReleaseAsset(owner: String, repo: String, tag: String?): Pair<String, String>? {
        val endpoints = if (!tag.isNullOrBlank()) {
            listOf("https://api.github.com/repos/$owner/$repo/releases/tags/$tag")
        } else {
            listOf(
                "https://api.github.com/repos/$owner/$repo/releases/latest",
                "https://api.github.com/repos/$owner/$repo/releases",
            )
        }
        for (apiUrl in endpoints) {
            val body = fetchTextIfOk(apiUrl, accept = "application/vnd.github+json") ?: continue
            val candidate = if (body.trimStart().startsWith("[")) {
                val arr = runCatching { com.google.gson.JsonParser.parseString(body).takeIf { it.isJsonArray }?.asJsonArray }.getOrNull() ?: continue
                arr.mapNotNull { it.takeIf { el -> el.isJsonObject }?.asJsonObject }
                    .firstOrNull { !it.boolOrFalse("draft") && pickBestZipAsset(it) != null }
            } else {
                KryptonModuleManifestParser.parseJsonObject(body)
            } ?: continue
            val assetUrl = pickBestZipAsset(candidate) ?: continue
            val tagName = candidate.stringOrNull("tag_name") ?: tag ?: "latest"
            return assetUrl to tagName
        }
        return null
    }

    private fun pickBestZipAsset(release: JsonObject): String? {
        val assets = release.arrayOrNull("assets") ?: return null
        var fallbackZip: String? = null
        for (el in assets) {
            val asset = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
            val name = asset.stringOrNull("name")?.lowercase() ?: continue
            val dlUrl = asset.stringOrNull("browser_download_url") ?: continue
            if (!ModuleUrlGuard.isSafeHttpsUrl(dlUrl, resolveDns = true)) continue
            if (name.endsWith(".zip") && (name.contains("kryptonmodule") || name.contains("mochyymodule"))) {
                return dlUrl
            }
            if (fallbackZip == null && name.endsWith(".zip")) {
                fallbackZip = dlUrl
            }
        }
        return fallbackZip
    }

    private fun fetchGitHubDefaultBranch(owner: String, repo: String): String? {
        val body = fetchTextIfOk("https://api.github.com/repos/$owner/$repo", accept = "application/vnd.github+json")
            ?: return null
        return KryptonModuleManifestParser.parseJsonObject(body)?.stringOrNull("default_branch")
    }

    private fun checkRemoteManifest(
        manifestUrl: String,
        sourceUrl: String,
        sourceLabel: String,
    ): KryptonModuleCheckResult {
        if (!ModuleUrlGuard.isSafeHttpsUrl(manifestUrl, resolveDns = true)) {
            return KryptonModuleCheckResult.Failure("Resolved manifest link failed security check")
        }
        var stageWrapper: File? = null
        return try {
            val text = fetchTextLimited(manifestUrl, ModuleUrlGuard.MAX_MANIFEST_BYTES)
                ?: return KryptonModuleCheckResult.Failure("Couldn't download manifest.json from that link")
            val json = KryptonModuleManifestParser.parseJsonObject(text.trimStart('\uFEFF'))
                ?: return KryptonModuleCheckResult.Failure("manifest.json at that link isn't valid JSON")
            val validationError = validateManifestObject(json)
            if (validationError != null) {
                return KryptonModuleCheckResult.Failure(validationError)
            }

            val stageId = UUID.randomUUID().toString()
            stageWrapper = File(stagingRootDir, stageId).apply { mkdirs() }
            val contentRoot = File(stageWrapper, "content").apply { mkdirs() }
            File(contentRoot, "manifest.json").writeText(text, Charsets.UTF_8)

            registerStaged(
                stageId = stageId,
                stageWrapper = stageWrapper,
                contentRoot = contentRoot,
                manifestJson = json,
                origin = KryptonModuleOrigin.WEB,
                sourceUrl = sourceUrl,
                sourceLabel = sourceLabel,
                fallbackName = manifestUrl.substringBeforeLast('/').substringAfterLast('/'),
                manifestSourceKind = "manifest_json",
            )
        } catch (e: Exception) {
            runCatching { stageWrapper?.deleteRecursively() }
            KryptonModuleCheckResult.Failure(e.message ?: "Failed to read manifest.json")
        }
    }

    private fun downloadAndStageZipOrManifest(url: String, sourceUrl: String): KryptonModuleCheckResult {
        val tempFile = File.createTempFile("krypton_dl_", ".bin", stagingRootDir)
        var stageWrapper: File? = null
        try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "KryptonPlayer-Modules/1.0")
                .build()
            val contentType: String
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return KryptonModuleCheckResult.Failure("Download failed (HTTP ${resp.code})")
                }
                contentType = resp.header("Content-Type")?.lowercase().orEmpty()
                val body = resp.body ?: return KryptonModuleCheckResult.Failure("Empty download response")
                val ok = body.byteStream().use { input ->
                    copyLimited(input, tempFile, ModuleZipGuard.MAX_TOTAL_BYTES) != null
                }
                if (!ok) return KryptonModuleCheckResult.Failure("Module pack exceeds 24 MB limit")
            }
            if (isZipFile(tempFile)) {
                return stageZipFile(
                    zipFile = tempFile,
                    origin = KryptonModuleOrigin.WEB,
                    sourceUrl = sourceUrl,
                    sourceLabel = hostOf(url),
                    fallbackName = url.substringAfterLast('/').substringBefore('?'),
                )
            }
            if (contentType.contains("json") || tempFile.length() <= ModuleUrlGuard.MAX_MANIFEST_BYTES) {
                val maybeJson = runCatching { tempFile.readText(Charsets.UTF_8).trimStart('\uFEFF', ' ', '\t', '\r', '\n') }.getOrNull()
                if (maybeJson != null && maybeJson.startsWith("{")) {
                    val json = KryptonModuleManifestParser.parseJsonObject(maybeJson)
                    if (json != null) {
                        val validationError = validateManifestObject(json)
                        if (validationError != null) {
                            return KryptonModuleCheckResult.Failure(validationError)
                        }
                        val stageId = UUID.randomUUID().toString()
                        stageWrapper = File(stagingRootDir, stageId).apply { mkdirs() }
                        val contentRoot = File(stageWrapper, "content").apply { mkdirs() }
                        File(contentRoot, "manifest.json").writeText(maybeJson, Charsets.UTF_8)
                        return registerStaged(
                            stageId = stageId,
                            stageWrapper = stageWrapper,
                            contentRoot = contentRoot,
                            manifestJson = json,
                            origin = KryptonModuleOrigin.WEB,
                            sourceUrl = sourceUrl,
                            sourceLabel = hostOf(url),
                            fallbackName = json.stringOrNull("name") ?: hostOf(url),
                            manifestSourceKind = "manifest_json",
                        )
                    }
                }
            }
            // Mochi-style web module base URL fallback: strip query/fragment before appending /manifest.json.
            val cleanBase = url.substringBefore('#').substringBefore('?').trimEnd('/')
            val isAlreadyManifestOrZip = cleanBase.endsWith("/manifest.json", ignoreCase = true) ||
                cleanBase.endsWith("/module.json", ignoreCase = true) ||
                cleanBase.endsWith(".zip", ignoreCase = true)
            if (!isAlreadyManifestOrZip) {
                val fallback = checkRemoteManifest("$cleanBase/manifest.json", sourceUrl, hostOf(url))
                if (fallback is KryptonModuleCheckResult.Ready) return fallback
            }
            return KryptonModuleCheckResult.Failure(
                "That link isn't a valid module .zip or manifest.json (got ${contentType.ifBlank { "unknown file" }})",
            )
        } catch (e: Exception) {
            runCatching { stageWrapper?.deleteRecursively() }
            return KryptonModuleCheckResult.Failure(e.message ?: "Failed to download module")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun downloadAndStageZip(
        zipUrl: String,
        sourceUrl: String,
        sourceLabel: String,
        subPath: String?,
    ): KryptonModuleCheckResult {
        if (!ModuleUrlGuard.isSafeHttpsUrl(zipUrl, resolveDns = true)) {
            return KryptonModuleCheckResult.Failure("Resolved download link failed security check")
        }
        val tempFile = File.createTempFile("krypton_mod_", ".zip", stagingRootDir)
        try {
            val req = Request.Builder()
                .url(zipUrl)
                .header("User-Agent", "KryptonPlayer-Modules/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return KryptonModuleCheckResult.Failure("Download failed (HTTP ${resp.code})")
                }
                val body = resp.body ?: return KryptonModuleCheckResult.Failure("Empty download response")
                val ok = body.byteStream().use { input ->
                    copyLimited(input, tempFile, ModuleZipGuard.MAX_TOTAL_BYTES) != null
                }
                if (!ok) return KryptonModuleCheckResult.Failure("Module pack exceeds 24 MB limit")
            }
            return stageZipFile(
                zipFile = tempFile,
                origin = KryptonModuleOrigin.WEB,
                sourceUrl = sourceUrl,
                sourceLabel = sourceLabel,
                fallbackName = zipUrl.substringAfterLast('/').substringBefore('?'),
                subPathFilter = subPath,
            )
        } catch (e: Exception) {
            return KryptonModuleCheckResult.Failure(e.message ?: "Failed to download module pack")
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * Two-pass ZIP extraction:
     * 1. Scan archive safely (skipping `__MACOSX`/`.DS_Store`) to find the shallowest `manifest.json`.
     * 2. Extract ONLY files inside `manifest.json`'s parent directory, enforcing strict zero-code-execution
     *    checks on module content so repo-root helper scripts like `build.sh` outside `module/` never break imports.
     */
    private fun stageZipFile(
        zipFile: File,
        origin: KryptonModuleOrigin,
        sourceUrl: String?,
        sourceLabel: String,
        fallbackName: String,
        subPathFilter: String? = null,
    ): KryptonModuleCheckResult {
        if (isMochyPackFile(zipFile)) {
            return KryptonModuleCheckResult.Failure(
                "Binary .mochypck packs contain compiled code and aren't supported in Krypton's zero-code sandbox.",
            )
        }
        if (!isZipFile(zipFile)) {
            return KryptonModuleCheckResult.Failure("That file isn't a valid .zip module pack")
        }
        val normalizedSubPath = subPathFilter?.trim('/')?.takeIf { it.isNotEmpty() }
        // Pass 1: Locate shallowest manifest.json (or module.json fallback; depth <= 3).
        val manifestCandidates = mutableListOf<String>()
        val fallbackModuleCandidates = mutableListOf<String>()
        var sawPackJson = false
        var scanCount = 0
        runCatching {
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                while (true) {
                    val ze = zip.nextEntry ?: break
                    if (ze.isDirectory) continue
                    val clean = ze.name.replace('\\', '/').trimStart('/')
                    if (ModuleZipGuard.shouldSkipEntryName(clean)) continue
                    scanCount++
                    if (scanCount > ModuleZipGuard.MAX_ZIP_ENTRIES) {
                        return KryptonModuleCheckResult.Failure("Pack has too many files (max ${ModuleZipGuard.MAX_ZIP_ENTRIES})")
                    }
                    if (!ModuleZipGuard.isSafePath(clean)) {
                        return KryptonModuleCheckResult.Failure("Refused unsafe path in archive: $clean")
                    }
                    if (clean.equals("pack.json", ignoreCase = true) || clean.endsWith("/pack.json", ignoreCase = true)) {
                        sawPackJson = true
                    }
                    val depth = clean.count { it == '/' }
                    if (normalizedSubPath == null && depth > 3) continue
                    if (normalizedSubPath != null && depth > 6) continue
                    val isManifest = clean.equals("manifest.json", ignoreCase = true) ||
                        clean.endsWith("/manifest.json", ignoreCase = true)
                    val isModuleJson = clean.equals("module.json", ignoreCase = true) ||
                        clean.endsWith("/module.json", ignoreCase = true)
                    if (isManifest || isModuleJson) {
                        val targetList = if (isManifest) manifestCandidates else fallbackModuleCandidates
                        if (normalizedSubPath == null) {
                            targetList += clean
                        } else {
                            // Repo source archives wrap files under `<repo>-<branch>/`.
                            val withoutRoot = if (clean.contains('/')) clean.substringAfter('/') else clean
                            if (withoutRoot.equals("$normalizedSubPath/manifest.json", ignoreCase = true) ||
                                withoutRoot.equals("$normalizedSubPath/module.json", ignoreCase = true) ||
                                withoutRoot.startsWith("$normalizedSubPath/", ignoreCase = true)
                            ) {
                                targetList += clean
                            }
                        }
                    }
                }
            }
        }.onFailure { err ->
            return KryptonModuleCheckResult.Failure(err.message ?: "Couldn't read module archive")
        }

        val manifestPath = manifestCandidates.minByOrNull { path -> path.count { it == '/' } }
            ?: fallbackModuleCandidates.minByOrNull { path -> path.count { it == '/' } }
            ?: return KryptonModuleCheckResult.Failure(
                when {
                    sawPackJson -> "Found pack.json (compiled pack source), not a declarative module manifest.json."
                    normalizedSubPath != null -> "No manifest.json found inside $normalizedSubPath"
                    else -> "Module pack is missing manifest.json"
                },
            )
        val manifestFileName = manifestPath.substringAfterLast('/')
        val contentPrefix = if (manifestPath.contains('/')) manifestPath.substringBeforeLast('/') + "/" else ""

        // Pass 2: Extract strictly entries under contentPrefix.
        val stageId = UUID.randomUUID().toString()
        val stageWrapper = File(stagingRootDir, stageId).apply { mkdirs() }
        val contentRoot = File(stageWrapper, "content").apply { mkdirs() }
        try {
            var extractedCount = 0
            var totalBytes = 0L
            ZipInputStream(zipFile.inputStream().buffered()).use { zip ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val ze = zip.nextEntry ?: break
                    if (ze.isDirectory) continue
                    val clean = ze.name.replace('\\', '/').trimStart('/')
                    if (ModuleZipGuard.shouldSkipEntryName(clean)) continue
                    if (contentPrefix.isNotEmpty() && !clean.startsWith(contentPrefix)) continue
                    val relPath = if (contentPrefix.isNotEmpty()) clean.removePrefix(contentPrefix) else clean
                    if (relPath.isEmpty()) continue
                    if (!ModuleZipGuard.isSafeEntryName(relPath)) {
                        runCatching { stageWrapper.deleteRecursively() }
                        return KryptonModuleCheckResult.Failure("Refused unsafe or executable file in module: $relPath")
                    }
                    extractedCount++
                    if (extractedCount > ModuleZipGuard.MAX_ZIP_ENTRIES) {
                        runCatching { stageWrapper.deleteRecursively() }
                        return KryptonModuleCheckResult.Failure("Module has too many files (max ${ModuleZipGuard.MAX_ZIP_ENTRIES})")
                    }
                    val outFile = ModuleZipGuard.resolveSafeChild(contentRoot, relPath)
                        ?: run {
                            runCatching { stageWrapper.deleteRecursively() }
                            return KryptonModuleCheckResult.Failure("Invalid entry path: $relPath")
                        }
                    outFile.parentFile?.mkdirs()
                    var entryBytes = 0L
                    FileOutputStream(outFile).use { out ->
                        while (true) {
                            val read = zip.read(buf)
                            if (read < 0) break
                            entryBytes += read
                            totalBytes += read
                            if (entryBytes > ModuleZipGuard.MAX_ENTRY_BYTES) {
                                runCatching { stageWrapper.deleteRecursively() }
                                return KryptonModuleCheckResult.Failure("File exceeds 6 MB limit: $relPath")
                            }
                            if (totalBytes > ModuleZipGuard.MAX_TOTAL_BYTES) {
                                runCatching { stageWrapper.deleteRecursively() }
                                return KryptonModuleCheckResult.Failure("Extracted module exceeds 24 MB limit")
                            }
                            out.write(buf, 0, read)
                        }
                    }
                    zip.closeEntry()
                    if (ModuleZipGuard.isSuspiciousCompressionRatio(ze.compressedSize, entryBytes)) {
                        runCatching { stageWrapper.deleteRecursively() }
                        return KryptonModuleCheckResult.Failure("Refused suspiciously compressed file: $relPath")
                    }
                }
            }

            val manifestFile = File(contentRoot, manifestFileName).takeIf { it.isFile }
                ?: File(contentRoot, "manifest.json")
            if (!manifestFile.isFile) {
                runCatching { stageWrapper.deleteRecursively() }
                return KryptonModuleCheckResult.Failure("Module pack is missing manifest.json")
            }
            val manifestJson = KryptonModuleManifestParser.parseJsonObject(manifestFile.readText(Charsets.UTF_8).trimStart('\uFEFF'))
                ?: run {
                    runCatching { stageWrapper.deleteRecursively() }
                    return KryptonModuleCheckResult.Failure("manifest.json is not valid JSON")
                }
            if (manifestFile.name != "manifest.json") {
                manifestFile.copyTo(File(contentRoot, "manifest.json"), overwrite = true)
            }
            val validationError = validateManifestObject(manifestJson)
            if (validationError != null) {
                runCatching { stageWrapper.deleteRecursively() }
                return KryptonModuleCheckResult.Failure(validationError)
            }

            return registerStaged(
                stageId = stageId,
                stageWrapper = stageWrapper,
                contentRoot = contentRoot,
                manifestJson = manifestJson,
                origin = origin,
                sourceUrl = sourceUrl,
                sourceLabel = sourceLabel,
                fallbackName = fallbackName,
                manifestSourceKind = "zip",
            )
        } catch (e: Exception) {
            runCatching { stageWrapper.deleteRecursively() }
            return KryptonModuleCheckResult.Failure(e.message ?: "Failed to unpack module")
        }
    }

    private fun registerStaged(
        stageId: String,
        stageWrapper: File,
        contentRoot: File,
        manifestJson: JsonObject,
        origin: KryptonModuleOrigin,
        sourceUrl: String?,
        sourceLabel: String,
        fallbackName: String,
        manifestSourceKind: String,
    ): KryptonModuleCheckResult {
        val rawId = manifestJson.stringOrNull("id") ?: fallbackName.substringBeforeLast('.')
        val safeId = ModuleZipGuard.sanitizeId(rawId)
        val parsed = buildEntryFromManifest(
            safeId = safeId,
            manifest = manifestJson,
            moduleDir = contentRoot,
            origin = origin,
            sourceUrl = sourceUrl,
            priority = 0,
            enabled = false,
            previousSettingValues = emptyMap(),
            manifestSourceKind = manifestSourceKind,
        )
        val isUpdate = synchronized(lock) { _entries.value.any { it.id == safeId } }
        val preview = KryptonModulePreview(
            stagingId = stageId,
            id = safeId,
            name = parsed.entry.name,
            version = parsed.entry.version,
            description = parsed.entry.description,
            author = parsed.entry.author,
            category = parsed.entry.category,
            flairs = parsed.entry.flairs,
            origin = origin,
            sourceLabel = sourceLabel,
            iconPath = parsed.entry.iconPath,
            accentHex = parsed.entry.colors.accentHex,
            settingsCount = parsed.entry.settings.size,
            shaderCount = parsed.entry.shaderFiles.size,
            pageCount = parsed.entry.pageCount,
            endpoints = parsed.entry.endpoints,
            warnings = parsed.warnings,
            isUpdate = isUpdate,
        )
        synchronized(lock) {
            // Keep staging cache bounded (max 4 concurrent previews).
            while (stagedImports.size >= 4) {
                val oldestKey = stagedImports.keys.firstOrNull() ?: break
                val evicted = stagedImports.remove(oldestKey)
                runCatching { evicted?.stageWrapper?.deleteRecursively() }
            }
            stagedImports[stageId] = StagedImport(
                id = stageId,
                stageWrapper = stageWrapper,
                contentRoot = contentRoot,
                manifestJson = manifestJson,
                origin = origin,
                sourceUrl = sourceUrl,
                manifestSourceKind = manifestSourceKind,
                preview = preview,
                warnings = parsed.warnings,
            )
        }
        return KryptonModuleCheckResult.Ready(preview)
    }

    private data class ParsedModule(val entry: KryptonModuleEntry, val warnings: List<String>)

    private fun buildEntryFromManifest(
        safeId: String,
        manifest: JsonObject,
        moduleDir: File,
        origin: KryptonModuleOrigin,
        sourceUrl: String?,
        priority: Int,
        enabled: Boolean,
        previousSettingValues: Map<String, String>,
        manifestSourceKind: String,
    ): ParsedModule {
        val warnings = mutableListOf<String>()
        val name = manifest.stringOrNull("name") ?: safeId
        val version = manifest.stringOrNull("version") ?: "1.0.0"
        val description = manifest.stringOrNull("description") ?: "Imported module pack"
        val author = manifest.stringOrNull("author").orEmpty()
        val resources = KryptonModuleManifestParser.parseResources(manifest)
        val category = KryptonModuleManifestParser.inferCategory(manifest, resources)
        val flairs = buildList {
            manifest.arrayOrNull("flairs")?.forEach { el ->
                el.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            }
        }

        val settings = KryptonModuleManifestParser.parseSettings(manifest)
        val validKeys = settings.map { it.key }.toSet()
        val keptSettingValues = previousSettingValues.filterKeys { it in validKeys }

        val rawLook = manifest.objOrNull("look").toStringMap()
        val themeObj = manifest.objOrNull("theme")
        val rawThemeColors = themeObj?.objOrNull("colors").toStringMap()
        val rawThemeSettings = themeObj?.objOrNull("settings").toStringMap()
        val nativeColors = manifest.objOrNull("colors")
        val glassObj = manifest.objOrNull("glass")
        val rawGlass = glassObj.toStringMap()

        val effectiveValues = buildMap {
            settings.forEach { put(it.key, it.defaultValue) }
            keptSettingValues.forEach { (k, v) -> put(k, v) }
        }

        val colors = KryptonModuleColors(
            accentHex = firstNonBlank(
                nativeColors?.stringOrNull("accent"),
                nativeColors?.stringOrNull("primary"),
                manifest.stringOrNull("accentColor"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["accent"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["primary"], effectiveValues),
                themeObj?.stringOrNull("accent"),
                rawLook["accentColor"],
            ),
            backgroundHex = firstNonBlank(
                nativeColors?.stringOrNull("background"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["background"], effectiveValues),
            ),
            surfaceHex = firstNonBlank(
                nativeColors?.stringOrNull("surface"),
                nativeColors?.stringOrNull("card"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["surface"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["card"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeSettings["card"], effectiveValues),
            ),
            inkHex = firstNonBlank(
                nativeColors?.stringOrNull("ink"),
                nativeColors?.stringOrNull("text"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["ink"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["text"], effectiveValues),
            ),
            mutedHex = firstNonBlank(
                nativeColors?.stringOrNull("muted"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["muted"], effectiveValues),
            ),
            lineHex = firstNonBlank(
                nativeColors?.stringOrNull("line"),
                nativeColors?.stringOrNull("divider"),
                nativeColors?.stringOrNull("border"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["line"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["divider"], effectiveValues),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["border"], effectiveValues),
            ),
            pressHex = firstNonBlank(
                nativeColors?.stringOrNull("press"),
                KryptonModuleManifestParser.resolveModuleVar(rawThemeColors["press"], effectiveValues),
            ),
            pureBlack = when {
                nativeColors != null && nativeColors.has("pureBlack") ->
                    KryptonModuleManifestParser.parseBool(nativeColors.stringOrNull("pureBlack"), null)
                rawLook.containsKey("pureBlack") ->
                    KryptonModuleManifestParser.parseBool(rawLook["pureBlack"], null)
                else -> null
            },
        )

        val blurRangeArr = glassObj?.arrayOrNull("blurRange")
        val blurRangeMin = blurRangeArr?.takeIf { it.size() >= 2 }?.get(0)?.let {
            runCatching { it.asFloat }.getOrNull()
        }
        val blurRangeMax = blurRangeArr?.takeIf { it.size() >= 2 }?.get(1)?.let {
            runCatching { it.asFloat }.getOrNull()
        }
        val blurByKey = glassObj?.stringOrNull("blurBy")?.removePrefix("$")?.substringBefore('|')?.trim()
        val fallbackObj = glassObj?.objOrNull("fallback")

        val iconPath = resolveAssetFile(moduleDir, manifest.stringOrNull("icon"))
        val bannerPath = resolveAssetFile(moduleDir, manifest.stringOrNull("banner"))
        val fontDeclared = manifest.objOrNull("font")?.stringOrNull("regular")
        val fontPath = resolveAssetFile(moduleDir, fontDeclared)
        if (!fontDeclared.isNullOrBlank() && fontPath == null && manifestSourceKind == "zip") {
            warnings += "Optional font not bundled ($fontDeclared) — using app font"
        }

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

        val glassDeclared = glassObj?.stringOrNull("shader")
        val glassShaderFile = resolveAssetFile(moduleDir, glassDeclared)
            ?: shaderFiles.firstOrNull { File(it).name.contains("glass", ignoreCase = true) }
        val backdropShaderFiles = shaderFiles.filter { path ->
            val fileName = File(path).name
            path != glassShaderFile && (
                fileName.contains("mesh", ignoreCase = true) ||
                    fileName.contains("backdrop", ignoreCase = true) ||
                    fileName.contains("luminous", ignoreCase = true)
                )
        }
        // Prefer mesh_backdrop if available, else first backdrop shader (user can switch on detail screen).
        val backdropShaderFile = backdropShaderFiles.firstOrNull { File(it).name.contains("mesh", ignoreCase = true) }
            ?: backdropShaderFiles.firstOrNull()

        val tabIconPaths = KryptonModuleManifestParser.parseTabIconPaths(manifest) { rel ->
            resolveAssetFile(moduleDir, rel)
        }
        val pageCount = manifest.arrayOrNull("pages")?.size() ?: 0

        val endpoints = buildList {
            manifest.arrayOrNull("endpoints")?.forEach { el ->
                el.takeIf { it.isJsonPrimitive }?.asString?.takeIf { ModuleUrlGuard.isSafeHttpsUrl(it) }?.let(::add)
            }
            manifest.stringOrNull("apiUrl")?.takeIf { ModuleUrlGuard.isSafeHttpsUrl(it) }?.let(::add)
            manifest.stringOrNull("url")?.takeIf { ModuleUrlGuard.isSafeHttpsUrl(it) }?.let(::add)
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
                    if (settings.isNotEmpty()) add("${settings.size} Options")
                    if (colors.accentHex != null) add("Theme")
                    if (resources.isNotEmpty()) addAll(resources.take(2).map { it.replaceFirstChar(Char::titlecase) })
                    if (endpoints.isNotEmpty()) add("HTTPS")
                }
            },
            origin = origin,
            enabled = enabled,
            priority = priority,
            addedAt = System.currentTimeMillis(),
            sourceUrl = sourceUrl,
            iconPath = iconPath,
            bannerPath = bannerPath,
            colors = colors,
            shaderFiles = shaderFiles,
            glassShaderFile = glassShaderFile,
            backdropShaderFile = backdropShaderFile,
            backdropShaderFiles = backdropShaderFiles,
            shaderValidationErrors = shaderErrors,
            fontPath = fontPath,
            endpoints = endpoints,
            resources = resources,
            isBuiltIn = false,
            settings = settings,
            settingValues = keptSettingValues,
            rawLook = rawLook,
            rawThemeColors = rawThemeColors,
            rawThemeSettings = rawThemeSettings,
            rawGlass = rawGlass,
            glassBlurDp = glassObj?.floatOrNull("blur"),
            glassBlurRangeMin = blurRangeMin,
            glassBlurRangeMax = blurRangeMax,
            glassBlurByKey = blurByKey,
            glassTintHex = fallbackObj?.stringOrNull("tint"),
            glassRimHex = fallbackObj?.stringOrNull("rim"),
            glassSheen = fallbackObj?.floatOrNull("sheen"),
            tabIconPaths = tabIconPaths,
            pageCount = pageCount,
            manifestSourceKind = manifestSourceKind,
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

    private fun hostOf(url: String): String =
        url.substringAfter("://").substringBefore('/').ifBlank { "web" }

    private fun isMochyPackFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 'M'.code.toByte() &&
                    header[1] == 'P'.code.toByte() &&
                    header[2] == 'C'.code.toByte() &&
                    header[3] == 'K'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun isZipFile(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(4)
                val read = input.read(header)
                read == 4 &&
                    header[0] == 'P'.code.toByte() &&
                    header[1] == 'K'.code.toByte() &&
                    (header[2] == 3.toByte() || header[2] == 5.toByte() || header[2] == 7.toByte())
            }
        }.getOrDefault(false)
    }

    private fun copyLimited(input: InputStream, dest: File, maxBytes: Long): Long? {
        var total = 0L
        FileOutputStream(dest).use { out ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buf, 0, read)
            }
        }
        return total
    }

    private fun fetchTextIfOk(url: String, accept: String): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", "KryptonPlayer-Modules/1.0")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string()
        }
    }.getOrNull()

    private fun fetchTextLimited(url: String, maxBytes: Long): String? = runCatching {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "KryptonPlayer-Modules/1.0")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body ?: return null
            val bytes = body.byteStream().use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) return null
                    out.write(buf, 0, read)
                }
                out.toByteArray()
            }
            bytes.toString(Charsets.UTF_8)
        }
    }.getOrNull()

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
        return KryptonModuleManifestParser.resolveActiveLook(activeLooks, ::readShaderSource)
    }

    private fun readInstalledEntries(): List<KryptonModuleEntry> {
        if (!registryFile.isFile) return emptyList()
        return runCatching {
            val root = KryptonModuleManifestParser.parseJsonObject(registryFile.readText(Charsets.UTF_8))
                ?: return emptyList()
            val version = root.get("version")?.takeIf { it.isJsonPrimitive }?.asInt ?: 1
            val arr = root.arrayOrNull("installed") ?: JsonArray()
            val entries = buildList {
                for (el in arr) {
                    val o = el.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                    val id = o.stringOrNull("id") ?: continue
                    if (o.boolOrFalse("isBuiltIn")) continue
                    val migrated = if (version < 2) migrateLegacyEntry(o, id) else null
                    if (migrated != null) {
                        add(migrated)
                        continue
                    }
                    val rawEntry = runCatching { gson.fromJson(o, KryptonModuleEntry::class.java) }.getOrNull() ?: continue
                    // Guard against nulls if any older schema field or nested field was missing during Gson deserialization.
                    val normalizedSettings = rawEntry.settings.orEmpty().mapNotNull { s ->
                        val key = (s.key as String?)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val normalizedOptions = s.options.orEmpty().mapNotNull { opt ->
                            val value = (opt.value as String?) ?: return@mapNotNull null
                            opt.copy(
                                value = value,
                                label = (opt.label as String?) ?: value,
                                look = opt.look.orEmpty(),
                                glass = opt.glass.orEmpty(),
                            )
                        }
                        s.copy(
                            key = key,
                            label = (s.label as String?) ?: key,
                            kind = (s.kind as KryptonModuleSettingKind?) ?: KryptonModuleSettingKind.TEXT,
                            defaultValue = (s.defaultValue as String?) ?: "",
                            options = normalizedOptions,
                            lookOnTrue = s.lookOnTrue.orEmpty(),
                            glassOnTrue = s.glassOnTrue.orEmpty(),
                        )
                    }
                    val normalized = rawEntry.copy(
                        id = id,
                        name = (rawEntry.name as String?)?.takeIf { it.isNotBlank() } ?: id,
                        version = (rawEntry.version as String?)?.takeIf { it.isNotBlank() } ?: "1.0.0",
                        description = (rawEntry.description as String?) ?: "",
                        author = (rawEntry.author as String?) ?: "",
                        flairs = rawEntry.flairs.orEmpty(),
                        shaderFiles = rawEntry.shaderFiles.orEmpty(),
                        backdropShaderFiles = rawEntry.backdropShaderFiles.orEmpty(),
                        shaderValidationErrors = rawEntry.shaderValidationErrors.orEmpty(),
                        endpoints = rawEntry.endpoints.orEmpty(),
                        resources = rawEntry.resources.orEmpty(),
                        settings = normalizedSettings,
                        settingValues = rawEntry.settingValues.orEmpty(),
                        rawLook = rawEntry.rawLook.orEmpty(),
                        rawThemeColors = rawEntry.rawThemeColors.orEmpty(),
                        rawThemeSettings = rawEntry.rawThemeSettings.orEmpty(),
                        rawGlass = rawEntry.rawGlass.orEmpty(),
                        tabIconPaths = rawEntry.tabIconPaths.orEmpty(),
                        colors = rawEntry.colors ?: KryptonModuleColors(),
                        origin = (rawEntry.origin as KryptonModuleOrigin?) ?: KryptonModuleOrigin.FILE,
                        category = (rawEntry.category as KryptonModuleCategory?) ?: KryptonModuleCategory.LOOKS,
                        manifestSourceKind = (rawEntry.manifestSourceKind as String?) ?: "zip",
                        isBuiltIn = false,
                    )
                    add(normalized)
                }
            }
            if (version < 2) persist(entries)
            entries
        }.getOrDefault(emptyList())
    }

    /** Upgrades v1 registry entries in-place by re-parsing their unpacked `manifest.json` on disk. */
    private fun migrateLegacyEntry(old: JsonObject, rawId: String): KryptonModuleEntry? {
        val safeId = ModuleZipGuard.sanitizeId(rawId)
        val moduleDir = ModuleZipGuard.resolveSafeChild(rootDir, safeId) ?: return null
        val manifestFile = File(moduleDir, "manifest.json")
        if (!manifestFile.isFile) return null
        val manifestJson = KryptonModuleManifestParser.parseJsonObject(manifestFile.readText(Charsets.UTF_8))
            ?: return null
        val origin = KryptonModuleOrigin.parse(old.stringOrNull("origin"))
        val enabled = old.boolOrFalse("enabled")
        val priority = old.get("priority")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asInt }.getOrNull() } ?: 0
        val sourceUrl = old.stringOrNull("sourceUrl")
        val addedAt = old.get("addedAt")?.takeIf { it.isJsonPrimitive }?.let { runCatching { it.asLong }.getOrNull() } ?: System.currentTimeMillis()
        return buildEntryFromManifest(
            safeId = safeId,
            manifest = manifestJson,
            moduleDir = moduleDir,
            origin = origin,
            sourceUrl = sourceUrl,
            priority = priority,
            enabled = enabled,
            previousSettingValues = emptyMap(),
            manifestSourceKind = "zip",
        ).entry.copy(addedAt = addedAt)
    }

    private fun persist(installed: List<KryptonModuleEntry>) {
        val root = JsonObject().apply {
            addProperty("version", 2)
            add("installed", gson.toJsonTree(installed.filterNot { it.isBuiltIn }))
        }
        val tmpFile = File(rootDir, "registry.json.tmp")
        runCatching {
            tmpFile.writeText(gson.toJson(root), Charsets.UTF_8)
            if (!tmpFile.renameTo(registryFile)) {
                registryFile.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }
}
