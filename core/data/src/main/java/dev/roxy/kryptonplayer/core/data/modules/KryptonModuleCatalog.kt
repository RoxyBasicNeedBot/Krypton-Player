package dev.roxy.kryptonplayer.core.data.modules

import android.content.Context
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

data class KryptonCatalogModule(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val category: KryptonModuleCategory,
    val description: String,
    val flairs: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val iconUrl: String? = null,
    val bannerUrl: String? = null,
    val previewUrls: List<String> = emptyList(),
    val installType: String = "github",
    val githubUrl: String? = null,
    val zipUrl: String? = null,
    val manifestUrl: String? = null,
    val telegramPostUrl: String = KryptonModuleCatalog.TELEGRAM_MODULES_TOPIC_URL,
    val accentHex: String? = null,
    val sizeBytes: Long = 0L,
    val updatedAt: String = "",
    val official: Boolean = false,
    val downloads: Int = 0,
) {
    /** Preferred safe HTTPS URL handed into [KryptonModuleRegistry.checkFromUrl]. */
    val preferredInstallUrl: String?
        get() = sequenceOf(zipUrl, githubUrl, manifestUrl)
            .firstOrNull { !it.isNullOrBlank() && it.startsWith("https://", ignoreCase = true) }

    val primaryShareUrl: String
        get() = sequenceOf(githubUrl, telegramPostUrl, zipUrl, manifestUrl)
            .firstOrNull { !it.isNullOrBlank() && it.startsWith("https://", ignoreCase = true) }
            ?: KryptonModuleCatalog.TELEGRAM_MODULES_TOPIC_URL
}

data class KryptonModuleCatalogSnapshot(
    val modules: List<KryptonCatalogModule> = emptyList(),
    val trendingIds: List<String> = emptyList(),
    val popularIds: List<String> = emptyList(),
    val topPickIds: List<String> = emptyList(),
    val telegramTopicUrl: String = KryptonModuleCatalog.TELEGRAM_MODULES_TOPIC_URL,
    val telegramTopicId: Int = KryptonModuleCatalog.TELEGRAM_MODULES_TOPIC_ID,
    val updatedAt: String = "",
    val fromCache: Boolean = false,
) {
    val byId: Map<String, KryptonCatalogModule> by lazy { modules.associateBy { it.id } }

    fun trendingModules(): List<KryptonCatalogModule> =
        trendingIds.mapNotNull { byId[it] }.ifEmpty { modules.sortedByDescending { it.downloads } }

    fun popularModules(): List<KryptonCatalogModule> =
        popularIds.mapNotNull { byId[it] }.ifEmpty { modules.sortedByDescending { it.downloads } }

    fun topPickModules(): List<KryptonCatalogModule> =
        topPickIds.mapNotNull { byId[it] }.ifEmpty { modules.filter { it.official }.ifEmpty { modules } }

    fun newestModules(): List<KryptonCatalogModule> =
        modules.sortedByDescending { it.updatedAt }

    fun bestIn(category: KryptonModuleCategory, limit: Int = 3): List<KryptonCatalogModule> =
        modules.filter { it.category == category }
            .sortedWith(compareByDescending<KryptonCatalogModule> { it.downloads }.thenByDescending { it.updatedAt })
            .take(limit)
}

data class KryptonModuleCatalogState(
    val snapshot: KryptonModuleCatalogSnapshot = KryptonModuleCatalogSnapshot(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val lastFetchedAtMs: Long = 0L,
)

@Singleton
class KryptonModuleCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    companion object {
        const val CATALOG_URL = "https://roxybasicneedbot.github.io/Krypton-Player/modules-catalog.json"
        const val TELEGRAM_MODULES_TOPIC_URL = "https://t.me/KryptonPlayer/713"
        const val TELEGRAM_MODULES_TOPIC_ID = 713
        private const val CACHE_FILE_NAME = "krypton_modules_catalog_cache.json"
        private const val PREFS_NAME = "krypton_module_store_prefs"
        private const val KEY_FAVOURITES = "favourite_module_ids"
        private const val MEMORY_CACHE_TTL_MS = 60_000L
        private const val MAX_CATALOG_BYTES = 512L * 1024L

        fun isLikelyUrlQuery(raw: String): Boolean {
            val q = raw.trim().lowercase(Locale.ROOT)
            if (q.isBlank() || q.any { it.isWhitespace() }) return false
            return q.startsWith("https://") ||
                q.startsWith("github.com/") ||
                q.startsWith("www.github.com/") ||
                q.startsWith("gitlab.com/") ||
                q.startsWith("codeberg.org/") ||
                q.endsWith(".zip") ||
                q.endsWith("manifest.json")
        }

        fun normalizeRepoKey(url: String?): String? {
            if (url.isNullOrBlank()) return null
            val normalized = KryptonModuleManifestParser.normalizeModuleUrl(url) ?: return null
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
            val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return null
            val segments = (uri.path ?: "")
                .trim('/')
                .split('/')
                .filter { it.isNotBlank() }
            if (segments.isEmpty()) return null
            if (segments.size >= 2 && (host == "github.com" || host == "raw.githubusercontent.com")) {
                val owner = segments[0].lowercase(Locale.ROOT)
                val repo = segments[1].removeSuffix(".git").lowercase(Locale.ROOT)
                if (owner.isNotBlank() && repo.isNotBlank()) return "github.com/$owner/$repo"
            }
            val path = (uri.path ?: "")
                .trimEnd('/')
                .removeSuffix(".git")
                .lowercase(Locale.ROOT)
            if (path.isBlank() || path == "/") return null
            return "$host$path"
        }

        fun matching(
            modules: List<KryptonCatalogModule>,
            query: String,
            selectedCategory: KryptonModuleCategory?,
            favouritesOnly: Boolean,
            favouriteIds: Set<String>,
        ): List<KryptonCatalogModule> {
            val words = query.trim().lowercase(Locale.ROOT)
                .split(Regex("\\s+"))
                .filter { it.isNotBlank() }
            return modules.filter { item ->
                if (favouritesOnly && item.id !in favouriteIds) return@filter false
                if (selectedCategory != null && item.category != selectedCategory) return@filter false
                if (words.isEmpty()) return@filter true
                val haystack = buildString {
                    append(item.name).append(' ')
                    append(item.author).append(' ')
                    append(item.description).append(' ')
                    append(item.category.wire).append(' ')
                    item.flairs.forEach { append(it).append(' ') }
                    item.tags.forEach { append(it).append(' ') }
                }.lowercase(Locale.ROOT)
                words.all { word -> haystack.contains(word) }
            }
        }

        private fun defaultSeedSnapshot(): KryptonModuleCatalogSnapshot = KryptonModuleCatalogSnapshot(
            modules = listOf(
                KryptonCatalogModule(
                    id = "krypton-subtitle-animation",
                    name = "Subtitle Animation",
                    version = "1.0.0",
                    author = "Krypton Community",
                    category = KryptonModuleCategory.SUBTITLES,
                    description = "Karaoke and lyrics-style animated subtitle presets, ASS timing templates, and live stage-glow AGSL shaders crafted for Krypton Player.",
                    flairs = listOf("Karaoke", "Lyrics Sync", "AGSL", "ASS Templates"),
                    tags = listOf("subtitles", "lyrics", "karaoke", "ass", "animation"),
                    iconUrl = "https://raw.githubusercontent.com/RoxyBasicNeedBot/krypton-subtitle-animation/main/module/images/icon.png",
                    bannerUrl = "https://raw.githubusercontent.com/RoxyBasicNeedBot/krypton-subtitle-animation/main/module/images/banner.png",
                    previewUrls = listOf("https://raw.githubusercontent.com/RoxyBasicNeedBot/krypton-subtitle-animation/main/module/images/banner.png"),
                    installType = "zip",
                    githubUrl = "https://github.com/RoxyBasicNeedBot/krypton-subtitle-animation",
                    zipUrl = "https://raw.githubusercontent.com/RoxyBasicNeedBot/krypton-subtitle-animation/main/Krypton-Player-Subtitle-Animation.zip",
                    manifestUrl = "https://raw.githubusercontent.com/RoxyBasicNeedBot/krypton-subtitle-animation/main/module/manifest.json",
                    telegramPostUrl = TELEGRAM_MODULES_TOPIC_URL,
                    accentHex = "#F5C518",
                    sizeBytes = 1_995_868L,
                    updatedAt = "2026-12-30T18:00:00Z",
                    official = true,
                    downloads = 120,
                ),
                KryptonCatalogModule(
                    id = "cupertino",
                    name = "Pearmochy",
                    version = "2.3.2",
                    author = "Mochy",
                    category = KryptonModuleCategory.LOOKS,
                    description = "Clean Apple-inspired liquid glass theme with progressive blur, refined typography, and custom icons.",
                    flairs = listOf("Liquid Glass", "Full UI", "Player"),
                    tags = listOf("look", "theme", "glass", "cupertino", "ios", "blur"),
                    iconUrl = "https://raw.githubusercontent.com/realidkroo/pearmochy/main/module/images/icon.png",
                    bannerUrl = "https://raw.githubusercontent.com/realidkroo/pearmochy/main/module/images/banner.png",
                    previewUrls = listOf("https://raw.githubusercontent.com/realidkroo/pearmochy/main/module/images/banner.png"),
                    installType = "github",
                    githubUrl = "https://github.com/realidkroo/pearmochy",
                    zipUrl = null,
                    manifestUrl = "https://raw.githubusercontent.com/realidkroo/pearmochy/main/module/manifest.json",
                    telegramPostUrl = TELEGRAM_MODULES_TOPIC_URL,
                    accentHex = "#2F8FFF",
                    sizeBytes = 0L,
                    updatedAt = "2026-12-29T12:00:00Z",
                    official = false,
                    downloads = 240,
                ),
            ),
            trendingIds = listOf("krypton-subtitle-animation", "cupertino"),
            popularIds = listOf("cupertino", "krypton-subtitle-animation"),
            topPickIds = listOf("krypton-subtitle-animation", "cupertino"),
            telegramTopicUrl = TELEGRAM_MODULES_TOPIC_URL,
            telegramTopicId = TELEGRAM_MODULES_TOPIC_ID,
            updatedAt = "2026-12-31T08:55:00Z",
            fromCache = true,
        )
    }

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val cacheFile by lazy {
        File(context.filesDir, CACHE_FILE_NAME)
    }

    private val httpClient: OkHttpClient by lazy {
        val guardedDns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val lower = hostname.lowercase(Locale.ROOT).trim()
                if (lower == "localhost" ||
                    lower.endsWith(".localhost") ||
                    lower.endsWith(".local") ||
                    lower.endsWith(".lan") ||
                    lower.endsWith(".internal") ||
                    lower.endsWith(".home.arpa")
                ) {
                    throw UnknownHostException("Blocked private host: $hostname")
                }
                val addrs = Dns.SYSTEM.lookup(hostname)
                if (addrs.isEmpty() || addrs.any(ModuleUrlGuard::isBlockedAddress)) {
                    throw UnknownHostException("Blocked non-public address for: $hostname")
                }
                return addrs
            }
        }
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .cookieJar(CookieJar.NO_COOKIES)
            .dns(guardedDns)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val _favouriteIds = MutableStateFlow(loadFavourites())
    val favouriteIds: StateFlow<Set<String>> = _favouriteIds.asStateFlow()

    private val _state = MutableStateFlow(
        KryptonModuleCatalogState(snapshot = loadDiskCache() ?: defaultSeedSnapshot()),
    )
    val state: StateFlow<KryptonModuleCatalogState> = _state.asStateFlow()

    private val refreshInFlight = AtomicBoolean(false)

    private fun loadFavourites(): Set<String> =
        prefs.getStringSet(KEY_FAVOURITES, emptySet())?.toSet().orEmpty()

    fun toggleFavourite(moduleId: String) {
        var updated = emptySet<String>()
        _favouriteIds.update { current ->
            updated = if (moduleId in current) current - moduleId else current + moduleId
            updated
        }
        prefs.edit().putStringSet(KEY_FAVOURITES, updated).apply()
    }

    suspend fun refresh(force: Boolean = false) {
        val currentState = _state.value
        val now = System.currentTimeMillis()
        if (!force && currentState.lastFetchedAtMs > 0L && (now - currentState.lastFetchedAtMs) < MEMORY_CACHE_TTL_MS) {
            return
        }
        if (!refreshInFlight.compareAndSet(false, true)) return
        try {
            _state.value = currentState.copy(isLoading = true, error = null)
            val result = withContext(Dispatchers.IO) { fetchRemoteCatalog() }
            if (result != null && result.modules.isNotEmpty()) {
                _state.value = KryptonModuleCatalogState(
                    snapshot = result,
                    isLoading = false,
                    error = null,
                    lastFetchedAtMs = System.currentTimeMillis(),
                )
            } else {
                val fallback = _state.value.snapshot.takeIf { it.modules.isNotEmpty() }
                    ?: loadDiskCache()
                    ?: defaultSeedSnapshot()
                _state.value = KryptonModuleCatalogState(
                    snapshot = fallback,
                    isLoading = false,
                    error = "Couldn't refresh live catalog — showing saved modules.",
                    lastFetchedAtMs = currentState.lastFetchedAtMs,
                )
            }
        } finally {
            refreshInFlight.set(false)
        }
    }

    private fun fetchRemoteCatalog(): KryptonModuleCatalogSnapshot? {
        val resp = executeSafeGet(CATALOG_URL) ?: return null
        return resp.use { response ->
            if (!response.isSuccessful) return@use null
            val body = response.body ?: return@use null
            val bytes = readLimited(body.byteStream(), MAX_CATALOG_BYTES) ?: return@use null
            val json = bytes.toString(Charsets.UTF_8)
            val parsed = parseCatalogJson(json, fromCache = false) ?: return@use null
            runCatching { cacheFile.writeText(json, Charsets.UTF_8) }
            parsed
        }
    }

    private fun executeSafeGet(initialUrl: String): Response? {
        var current = initialUrl
        repeat(4) {
            if (!ModuleUrlGuard.isSafeHttpsUrl(current, resolveDns = false)) return null
            val req = Request.Builder()
                .url(current)
                .header("User-Agent", "KryptonPlayer-ModuleStore/1.0")
                .header("Accept", "application/json")
                .build()
            val resp = runCatching { httpClient.newCall(req).execute() }.getOrNull() ?: return null
            if (resp.code in setOf(301, 302, 303, 307, 308)) {
                val location = resp.header("Location")
                resp.close()
                if (location.isNullOrBlank()) return null
                val next = runCatching { URI(current).resolve(location).toString() }.getOrNull() ?: return null
                if (!next.startsWith("https://", ignoreCase = true)) return null
                current = next
            } else {
                return resp
            }
        }
        return null
    }

    private fun readLimited(input: java.io.InputStream, maxBytes: Long): ByteArray? {
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            buffer.write(chunk, 0, read)
        }
        return buffer.toByteArray()
    }

    private fun loadDiskCache(): KryptonModuleCatalogSnapshot? {
        if (!cacheFile.exists() || cacheFile.length() <= 0L || cacheFile.length() > MAX_CATALOG_BYTES) {
            return null
        }
        val json = runCatching { cacheFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return parseCatalogJson(json, fromCache = true)
    }

    private fun parseCatalogJson(json: String, fromCache: Boolean): KryptonModuleCatalogSnapshot? =
        runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val topicUrl = root.safeHttpsOrNull("telegramTopicUrl") ?: TELEGRAM_MODULES_TOPIC_URL
            val topicId = root.optInt("telegramTopicId") ?: TELEGRAM_MODULES_TOPIC_ID
            val updatedAt = root.optString("updatedAt")
            val trendingIds = root.optStringList("trending")
            val popularIds = root.optStringList("popular")
            val topPickIds = root.optStringList("topPicks")

            val modulesArr = root.getAsJsonArray("modules") ?: return null
            val modules = modulesArr.mapNotNull { el ->
                if (!el.isJsonObject) return@mapNotNull null
                parseModuleItem(el.asJsonObject, topicUrl)
            }.distinctBy { it.id }
            if (modules.isEmpty()) return null
            KryptonModuleCatalogSnapshot(
                modules = modules,
                trendingIds = trendingIds,
                popularIds = popularIds,
                topPickIds = topPickIds,
                telegramTopicUrl = topicUrl,
                telegramTopicId = topicId,
                updatedAt = updatedAt,
                fromCache = fromCache,
            )
        }.getOrNull()

    private fun parseModuleItem(obj: JsonObject, defaultTopicUrl: String): KryptonCatalogModule? {
        val id = obj.optString("id").trim()
        val name = obj.optString("name").trim()
        if (id.isEmpty() || name.isEmpty()) return null

        val githubUrl = obj.safeHttpsOrNull("githubUrl")
        val zipUrl = obj.safeHttpsOrNull("zipUrl")
        val manifestUrl = obj.safeHttpsOrNull("manifestUrl")
        if (githubUrl == null && zipUrl == null && manifestUrl == null) return null

        val category = KryptonModuleCategory.parse(obj.optString("category"))
        val iconUrl = obj.safeHttpsOrNull("icon")
        val bannerUrl = obj.safeHttpsOrNull("banner")
        val previews = obj.optStringList("previews").filter { it.startsWith("https://", ignoreCase = true) }
        val topicUrl = obj.safeHttpsOrNull("telegramPostUrl") ?: defaultTopicUrl
        return KryptonCatalogModule(
            id = id,
            name = name,
            version = obj.optString("version").ifBlank { "1.0.0" },
            author = obj.optString("author").ifBlank { "Community" },
            category = category,
            description = obj.optString("description"),
            flairs = obj.optStringList("flairs").take(4),
            tags = obj.optStringList("tags"),
            iconUrl = iconUrl,
            bannerUrl = bannerUrl,
            previewUrls = previews,
            installType = obj.optString("installType").ifBlank { if (zipUrl != null) "zip" else "github" },
            githubUrl = githubUrl,
            zipUrl = zipUrl,
            manifestUrl = manifestUrl,
            telegramPostUrl = topicUrl,
            accentHex = obj.optString("accentHex").takeIf { it.startsWith("#") },
            sizeBytes = obj.optLong("sizeBytes") ?: 0L,
            updatedAt = obj.optString("updatedAt"),
            official = obj.optBoolean("official") ?: false,
            downloads = obj.optInt("downloads") ?: 0,
        )
    }

    private fun JsonObject.optString(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull }?.asString.orEmpty()

    private fun JsonObject.optInt(key: String): Int? =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull && it.asJsonPrimitive.isNumber }
            ?.let { runCatching { it.asInt }.getOrNull() }

    private fun JsonObject.optLong(key: String): Long? =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull && it.asJsonPrimitive.isNumber }
            ?.let { runCatching { it.asLong }.getOrNull() }

    private fun JsonObject.optBoolean(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive && !it.isJsonNull && it.asJsonPrimitive.isBoolean }
            ?.let { runCatching { it.asBoolean }.getOrNull() }

    private fun JsonObject.safeHttpsOrNull(key: String): String? {
        val raw = optString(key).trim()
        if (raw.isEmpty() || !ModuleUrlGuard.isSafeHttpsUrl(raw, resolveDns = false)) return null
        return raw
    }

    private fun JsonObject.optStringList(key: String): List<String> =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray
            ?.mapNotNull { el -> el.takeIf { it.isJsonPrimitive && !el.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() } }
            .orEmpty()
}
