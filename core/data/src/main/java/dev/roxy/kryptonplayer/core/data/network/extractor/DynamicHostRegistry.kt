package dev.roxy.kryptonplayer.core.data.network.extractor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DynamicHostRegistryStatus(
    val aliasCount: Int = 0,
    val blockedHostCount: Int = 0,
    val lastSyncedAtMs: Long = 0L,
    val feedUrl: String = "",
    val isSyncing: Boolean = false,
    val lastError: String? = null,
)

/**
 * CloudStream-style declarative host-domain alias registry.
 *
 * Allows updating rotated hoster mirror domains (FileMoon, VOE, StreamWish, DoodStream, etc.)
 * from a remote HTTPS JSON manifest or pasted JSON without shipping a new APK.
 * Strictly declarative strings only (no dynamic code execution).
 *
 * Expected JSON format:
 * ```json
 * {
 *   "version": 1,
 *   "aliases": {
 *     "FILEMOON": ["newmoon.xyz"],
 *     "VOE": ["newvoe.sx"],
 *     "STREAMWISH": ["newwish.to"]
 *   },
 *   "blockedHosts": ["bad-mirror.example"]
 * }
 * ```
 */
object DynamicHostRegistry {

    private const val PREFS_NAME = "krypton_dynamic_extractors"
    private const val KEY_JSON = "aliases_json"
    private const val KEY_FEED_URL = "aliases_feed_url"
    private const val KEY_LAST_SYNC = "aliases_last_sync_ms"
    private const val MAX_MANIFEST_BYTES = 256 * 1024
    private const val SYNC_TTL_MS = 6L * 60L * 60L * 1000L
    private const val MAX_ALIASES_PER_HOST = 64
    private const val MAX_BLOCKED_HOSTS = 256

    private val SAFE_HOST_TOKEN = Regex("^[a-z0-9.-]{3,120}$")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val lock = Any()

    @Volatile
    private var aliasesByKind: Map<StreamHostKind, List<String>> = emptyMap()

    @Volatile
    private var blockedHosts: Set<String> = emptySet()

    @Volatile
    private var loadedFromPrefs = false

    private val _status = MutableStateFlow(DynamicHostRegistryStatus())
    val status: StateFlow<DynamicHostRegistryStatus> = _status.asStateFlow()

    fun ensureLoaded(context: Context) {
        if (loadedFromPrefs) return
        synchronized(lock) {
            if (loadedFromPrefs) return
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedJson = prefs.getString(KEY_JSON, null)
            val feedUrl = prefs.getString(KEY_FEED_URL, "").orEmpty()
            val lastSync = prefs.getLong(KEY_LAST_SYNC, 0L)
            if (!savedJson.isNullOrBlank()) {
                runCatching { parseManifest(savedJson) }.getOrNull()?.let { (parsedAliases, parsedBlocked) ->
                    aliasesByKind = parsedAliases
                    blockedHosts = parsedBlocked
                }
            }
            loadedFromPrefs = true
            _status.value = DynamicHostRegistryStatus(
                aliasCount = aliasesByKind.values.sumOf { it.size },
                blockedHostCount = blockedHosts.size,
                lastSyncedAtMs = lastSync,
                feedUrl = feedUrl,
                isSyncing = false,
                lastError = null,
            )
        }
    }

    fun isHostBlocked(host: String): Boolean {
        val normalized = host.trim().lowercase(Locale.US).removePrefix("www.")
        if (normalized.isEmpty()) return false
        val blocked = blockedHosts
        return blocked.isNotEmpty() && blocked.any { normalized == it || normalized.endsWith(".$it") }
    }

    fun detectDynamicHostKind(host: String): StreamHostKind? {
        val normalized = host.trim().lowercase(Locale.US).removePrefix("www.")
        if (normalized.isEmpty()) return null
        val snapshot = aliasesByKind
        if (snapshot.isEmpty()) return null
        for ((kind, domains) in snapshot) {
            if (domains.any { token ->
                    if (token.endsWith(".")) {
                        token in normalized
                    } else {
                        normalized == token || normalized.endsWith(".$token") || token in normalized
                    }
                }
            ) {
                return kind
            }
        }
        return null
    }

    fun getAliasesFor(kind: StreamHostKind): List<String> = aliasesByKind[kind].orEmpty()

    suspend fun syncFromUrl(
        context: Context,
        feedUrl: String,
        force: Boolean = false,
    ): DynamicHostRegistryStatus = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        ensureLoaded(appContext)
        val trimmedUrl = feedUrl.trim()
        if (trimmedUrl.isEmpty()) {
            return@withContext _status.value.copy(lastError = "Enter an HTTPS JSON feed URL first")
        }
        if (!trimmedUrl.startsWith("https://", ignoreCase = true)) {
            val err = "Dynamic alias feed must use HTTPS"
            _status.value = _status.value.copy(isSyncing = false, lastError = err)
            return@withContext _status.value
        }
        val threat = StreamSecurityGuard.inspectRequestUrl(trimmedUrl, blockPrivateNetwork = true)
        if (threat.isBlocked) {
            val err = threat.reason ?: "Blocked unsafe feed URL"
            _status.value = _status.value.copy(isSyncing = false, lastError = err)
            return@withContext _status.value
        }

        val now = System.currentTimeMillis()
        val current = _status.value
        if (!force && current.feedUrl == trimmedUrl && current.lastSyncedAtMs > 0L && (now - current.lastSyncedAtMs) < SYNC_TTL_MS) {
            return@withContext current
        }

        _status.value = current.copy(isSyncing = true, lastError = null, feedUrl = trimmedUrl)
        return@withContext try {
            val req = Request.Builder()
                .url(trimmedUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "KryptonPlayer-AliasSync/1.0")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val err = "HTTP ${resp.code} while syncing aliases"
                    _status.value = _status.value.copy(isSyncing = false, lastError = err)
                    return@withContext _status.value
                }
                val body = resp.body ?: throw IllegalStateException("Empty response body")
                val rawJson = readBoundedUtf8(body, MAX_MANIFEST_BYTES)
                applyManifestLocked(appContext, rawJson, trimmedUrl, now)
            }
        } catch (t: Throwable) {
            val err = t.message?.take(120) ?: t.javaClass.simpleName
            _status.value = _status.value.copy(isSyncing = false, lastError = err)
            _status.value
        }
    }

    fun importAliasesJson(
        context: Context,
        rawJson: String,
    ): DynamicHostRegistryStatus {
        val appContext = context.applicationContext
        ensureLoaded(appContext)
        return runCatching {
            applyManifestLocked(appContext, rawJson, _status.value.feedUrl, System.currentTimeMillis())
        }.getOrElse { t ->
            val err = t.message?.take(120) ?: "Invalid JSON format"
            _status.value = _status.value.copy(isSyncing = false, lastError = err)
            _status.value
        }
    }

    fun clearAliases(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            aliasesByKind = emptyMap()
            blockedHosts = emptySet()
            loadedFromPrefs = true
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_JSON)
                .remove(KEY_LAST_SYNC)
                .apply()
            _status.value = DynamicHostRegistryStatus(
                aliasCount = 0,
                blockedHostCount = 0,
                lastSyncedAtMs = 0L,
                feedUrl = _status.value.feedUrl,
                isSyncing = false,
                lastError = null,
            )
        }
    }

    private fun applyManifestLocked(
        appContext: Context,
        rawJson: String,
        feedUrl: String,
        timestampMs: Long,
    ): DynamicHostRegistryStatus {
        val (parsedAliases, parsedBlocked) = parseManifest(rawJson)
        synchronized(lock) {
            aliasesByKind = parsedAliases
            blockedHosts = parsedBlocked
            loadedFromPrefs = true
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, rawJson.take(MAX_MANIFEST_BYTES))
                .putString(KEY_FEED_URL, feedUrl)
                .putLong(KEY_LAST_SYNC, timestampMs)
                .apply()
            val next = DynamicHostRegistryStatus(
                aliasCount = parsedAliases.values.sumOf { it.size },
                blockedHostCount = parsedBlocked.size,
                lastSyncedAtMs = timestampMs,
                feedUrl = feedUrl,
                isSyncing = false,
                lastError = null,
            )
            _status.value = next
            return next
        }
    }

    private fun parseManifest(rawJson: String): Pair<Map<StreamHostKind, List<String>>, Set<String>> {
        val root = JSONObject(rawJson)
        val aliasesObj = root.optJSONObject("aliases")
        val nextAliases = LinkedHashMap<StreamHostKind, List<String>>()
        if (aliasesObj != null) {
            val keys = aliasesObj.keys()
            while (keys.hasNext()) {
                val rawKey = keys.next()
                val kind = runCatching {
                    StreamHostKind.valueOf(rawKey.trim().uppercase(Locale.US))
                }.getOrNull() ?: continue
                if (!kind.supportsExtraction || kind == StreamHostKind.DIRECT || kind == StreamHostKind.GENERIC_WEB) {
                    continue
                }
                val arr = aliasesObj.optJSONArray(rawKey) ?: continue
                val cleanList = LinkedHashSet<String>()
                for (i in 0 until arr.length()) {
                    if (cleanList.size >= MAX_ALIASES_PER_HOST) break
                    val token = arr.optString(i).trim().lowercase(Locale.US).removePrefix("www.")
                    if (SAFE_HOST_TOKEN.matches(token) && !token.contains("..")) {
                        cleanList.add(token)
                    }
                }
                if (cleanList.isNotEmpty()) {
                    nextAliases[kind] = cleanList.toList()
                }
            }
        }

        val blockedArr = root.optJSONArray("blockedHosts")
        val nextBlocked = LinkedHashSet<String>()
        if (blockedArr != null) {
            for (i in 0 until blockedArr.length()) {
                if (nextBlocked.size >= MAX_BLOCKED_HOSTS) break
                val token = blockedArr.optString(i).trim().lowercase(Locale.US).removePrefix("www.")
                if (SAFE_HOST_TOKEN.matches(token) && !token.contains("..")) {
                    nextBlocked.add(token)
                }
            }
        }
        return nextAliases to nextBlocked
    }

    private fun readBoundedUtf8(body: okhttp3.ResponseBody, maxBytes: Int): String {
        val input = body.byteStream()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = input.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }
}
