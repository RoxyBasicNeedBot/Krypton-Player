package dev.roxy.kryptonplayer.settings.contributors

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

@Immutable
data class ContributorUiModel(
    val login: String,
    val avatarUrl: String,
    val profileUrl: String,
    val contributions: Int,
    val isLeadDev: Boolean = false,
)

enum class ContributorsSource {
    LIVE,
    CACHED,
    FALLBACK,
}

@Immutable
data class ContributorsSnapshot(
    val contributors: List<ContributorUiModel>,
    val lastUpdatedAtMs: Long = 0L,
    val source: ContributorsSource = ContributorsSource.FALLBACK,
    val errorMessage: String? = null,
)

/**
 * Fetches, persists, and broadcasts live GitHub contributors for RoxyBasicNeedBot/Krypton-Player.
 * Uses disk caching, short TTL refresh, and ETag validation so updates appear reliably without
 * losing real contributors during offline sessions or GitHub API rate limits.
 */
object GitHubContributorsRepository {
    private const val CONTRIBUTORS_URL =
        "https://api.github.com/repos/RoxyBasicNeedBot/Krypton-Player/contributors?per_page=100"
    internal const val LEAD_DEV_LOGIN = "RoxyBasicNeedBot"
    private const val TIMEOUT_MS = 8_000
    private const val CACHE_TTL_MS = 5 * 60_000L

    private const val PREFS_NAME = "krypton_github_contributors"
    private const val KEY_JSON = "contributors_json"
    private const val KEY_UPDATED_AT = "contributors_updated_at_ms"
    private const val KEY_ETAG = "contributors_etag"

    private val fetchMutex = Mutex()
    private val cacheLock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var diskLoaded: Boolean = false

    @Volatile
    private var cachedSnapshot: ContributorsSnapshot? = null

    @Volatile
    private var cachedEtag: String? = null

    private val _snapshotFlow = MutableStateFlow(
        ContributorsSnapshot(
            contributors = fallbackContributors(),
            lastUpdatedAtMs = 0L,
            source = ContributorsSource.FALLBACK,
        ),
    )
    val snapshotFlow: StateFlow<ContributorsSnapshot> = _snapshotFlow.asStateFlow()

    fun fallbackContributors(): List<ContributorUiModel> = listOf(
        ContributorUiModel(
            login = LEAD_DEV_LOGIN,
            avatarUrl = "https://github.com/$LEAD_DEV_LOGIN.png?size=160",
            profileUrl = "https://github.com/$LEAD_DEV_LOGIN",
            contributions = 0,
            isLeadDev = true,
        ),
    )

    /**
     * Initializes persistent disk cache lazily and emits any saved contributors immediately.
     */
    fun initCache(context: Context?) {
        if (context == null) return
        val safeContext = context.applicationContext ?: context
        synchronized(cacheLock) {
            appContext = safeContext
            if (diskLoaded) return
            diskLoaded = true

            val prefs = safePrefs(safeContext) ?: return
            val savedJson = prefs.getString(KEY_JSON, null).orEmpty()
            val savedUpdatedAt = prefs.getLong(KEY_UPDATED_AT, 0L)
            val savedEtag = prefs.getString(KEY_ETAG, null)?.takeIf { it.isNotBlank() }

            if (savedJson.isNotBlank()) {
                val parsed = runCatching { parseStoredContributors(savedJson) }.getOrNull()
                if (!parsed.isNullOrEmpty()) {
                    val snapshot = ContributorsSnapshot(
                        contributors = parsed,
                        lastUpdatedAtMs = savedUpdatedAt,
                        source = ContributorsSource.CACHED,
                    )
                    cachedSnapshot = snapshot
                    cachedEtag = savedEtag
                    _snapshotFlow.value = snapshot
                }
            }
        }
    }

    fun getCachedContributors(): List<ContributorUiModel> =
        cachedSnapshot?.contributors.orEmpty()

    fun getCachedSnapshot(context: Context? = null): ContributorsSnapshot {
        initCache(context)
        return cachedSnapshot ?: _snapshotFlow.value
    }

    fun isCacheStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        val snapshot = cachedSnapshot ?: return true
        if (snapshot.contributors.isEmpty() || snapshot.source == ContributorsSource.FALLBACK) {
            return true
        }
        return snapshot.lastUpdatedAtMs <= 0L || (nowMs - snapshot.lastUpdatedAtMs) >= CACHE_TTL_MS
    }

    suspend fun fetchContributors(forceRefresh: Boolean = false): List<ContributorUiModel> =
        refreshSnapshot(context = null, forceRefresh = forceRefresh).contributors

    suspend fun refreshSnapshot(
        context: Context? = null,
        forceRefresh: Boolean = false,
    ): ContributorsSnapshot = withContext(Dispatchers.IO) {
        initCache(context)

        val initial = cachedSnapshot
        if (!forceRefresh && initial != null && !isCacheStale()) {
            return@withContext initial
        }

        fetchMutex.withLock {
            val current = cachedSnapshot
            if (!forceRefresh && current != null && !isCacheStale()) {
                return@withLock current
            }

            val etagToSend = if (current != null && current.contributors.isNotEmpty()) {
                cachedEtag
            } else {
                null
            }

            val result = try {
                requestContributorsFromApi(etag = etagToSend)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                FetchResult.Error("GitHub unavailable right now")
            }

            val now = System.currentTimeMillis()
            val resolved = when (result) {
                is FetchResult.Success -> {
                    val fresh = ContributorsSnapshot(
                        contributors = result.contributors,
                        lastUpdatedAtMs = now,
                        source = ContributorsSource.LIVE,
                        errorMessage = null,
                    )
                    persistSnapshot(fresh, result.etag)
                    fresh
                }

                FetchResult.NotModified -> {
                    val base = current
                    if (base != null && base.contributors.isNotEmpty()) {
                        val validated = base.copy(
                            lastUpdatedAtMs = now,
                            source = ContributorsSource.LIVE,
                            errorMessage = null,
                        )
                        persistSnapshot(validated, cachedEtag)
                        validated
                    } else {
                        fallbackSnapshot("Unable to refresh contributors")
                    }
                }

                is FetchResult.Error -> {
                    if (current != null && current.contributors.isNotEmpty()) {
                        val preserved = current.copy(
                            source = ContributorsSource.CACHED,
                            errorMessage = result.message,
                        )
                        cachedSnapshot = preserved
                        preserved
                    } else {
                        fallbackSnapshot(result.message)
                    }
                }
            }

            _snapshotFlow.value = resolved
            resolved
        }
    }

    private fun fallbackSnapshot(errorMessage: String?): ContributorsSnapshot = ContributorsSnapshot(
        contributors = fallbackContributors(),
        lastUpdatedAtMs = 0L,
        source = ContributorsSource.FALLBACK,
        errorMessage = errorMessage,
    )

    private fun persistSnapshot(snapshot: ContributorsSnapshot, etag: String?) {
        synchronized(cacheLock) {
            cachedSnapshot = snapshot
            cachedEtag = etag
            val ctx = appContext ?: return
            val prefs = safePrefs(ctx) ?: return
            runCatching {
                val serialized = serializeContributors(snapshot.contributors)
                val editor = prefs.edit()
                    .putString(KEY_JSON, serialized)
                    .putLong(KEY_UPDATED_AT, snapshot.lastUpdatedAtMs)
                if (!etag.isNullOrBlank()) {
                    editor.putString(KEY_ETAG, etag)
                } else {
                    editor.remove(KEY_ETAG)
                }
                editor.apply()
            }
        }
    }

    private fun safePrefs(context: Context): SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }.getOrNull()

    private sealed interface FetchResult {
        data class Success(
            val contributors: List<ContributorUiModel>,
            val etag: String?,
        ) : FetchResult

        data object NotModified : FetchResult

        data class Error(val message: String) : FetchResult
    }

    private fun requestContributorsFromApi(etag: String?): FetchResult {
        val connection = (URL(CONTRIBUTORS_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "KryptonPlayer-Android")
            if (!etag.isNullOrBlank()) {
                setRequestProperty("If-None-Match", etag)
            }
        }

        return try {
            val statusCode = connection.responseCode
            when {
                statusCode == HttpURLConnection.HTTP_NOT_MODIFIED -> FetchResult.NotModified
                statusCode in 200..299 -> {
                    val payload = connection.inputStream.bufferedReader().use { it.readText() }
                    val parsed = parseContributorsJson(payload)
                    if (parsed.isEmpty()) {
                        FetchResult.Error("No contributors returned")
                    } else {
                        val responseEtag = connection.getHeaderField("ETag")?.takeIf { it.isNotBlank() }
                        FetchResult.Success(contributors = parsed, etag = responseEtag)
                    }
                }
                statusCode == HttpURLConnection.HTTP_FORBIDDEN || statusCode == 429 -> {
                    val remaining = connection.getHeaderField("X-RateLimit-Remaining")
                    val message = if (remaining == "0") {
                        "GitHub rate limit reached"
                    } else {
                        "GitHub request blocked (HTTP $statusCode)"
                    }
                    FetchResult.Error(message)
                }
                else -> FetchResult.Error("GitHub error (HTTP $statusCode)")
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseContributorsJson(payload: String): List<ContributorUiModel> {
        val trimmed = payload.trim()
        if (trimmed.isEmpty()) return emptyList()

        val jsonArray = JSONArray(trimmed)
        val rawParsed = ArrayList<ContributorUiModel>(jsonArray.length())

        for (i in 0 until jsonArray.length()) {
            val item = jsonArray.optJSONObject(i) ?: continue
            val login = item.optString("login", "").trim()
            val type = item.optString("type", "").trim()
            if (login.isBlank() ||
                type.equals("Bot", ignoreCase = true) ||
                login.endsWith("[bot]", ignoreCase = true)
            ) {
                continue
            }

            val avatarUrl = item.optString("avatar_url", "")
                .trim()
                .ifBlank { "https://github.com/$login.png?size=160" }
            val profileUrl = item.optString("html_url", "")
                .trim()
                .ifBlank { "https://github.com/$login" }
            val contributions = item.optInt("contributions", 0).coerceAtLeast(0)

            rawParsed.add(
                ContributorUiModel(
                    login = login,
                    avatarUrl = avatarUrl,
                    profileUrl = profileUrl,
                    contributions = contributions,
                    isLeadDev = false,
                ),
            )
        }

        if (rawParsed.isEmpty()) return emptyList()

        val sorted = rawParsed
            .distinctBy { it.login.lowercase() }
            .sortedByDescending { it.contributions }
        val hasExplicitLead = sorted.any { it.login.equals(LEAD_DEV_LOGIN, ignoreCase = true) }

        return sorted.mapIndexed { index, contributor ->
            val isLead = if (hasExplicitLead) {
                contributor.login.equals(LEAD_DEV_LOGIN, ignoreCase = true)
            } else {
                index == 0
            }
            contributor.copy(isLeadDev = isLead)
        }
    }

    private fun serializeContributors(list: List<ContributorUiModel>): String {
        val array = JSONArray()
        list.forEach { c ->
            array.put(
                JSONObject().apply {
                    put("login", c.login)
                    put("avatar_url", c.avatarUrl)
                    put("html_url", c.profileUrl)
                    put("contributions", c.contributions)
                    put("is_lead_dev", c.isLeadDev)
                },
            )
        }
        return array.toString()
    }

    private fun parseStoredContributors(raw: String): List<ContributorUiModel> {
        val array = JSONArray(raw)
        val result = ArrayList<ContributorUiModel>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val login = item.optString("login", "").trim()
            if (login.isBlank()) continue
            val avatarUrl = item.optString("avatar_url", "")
                .trim()
                .ifBlank { "https://github.com/$login.png?size=160" }
            val profileUrl = item.optString("html_url", "")
                .trim()
                .ifBlank { "https://github.com/$login" }
            val contributions = item.optInt("contributions", 0).coerceAtLeast(0)
            val isLead = item.optBoolean("is_lead_dev", login.equals(LEAD_DEV_LOGIN, ignoreCase = true))
            result.add(
                ContributorUiModel(
                    login = login,
                    avatarUrl = avatarUrl,
                    profileUrl = profileUrl,
                    contributions = contributions,
                    isLeadDev = isLead,
                ),
            )
        }
        return result
            .distinctBy { it.login.lowercase() }
            .sortedWith(compareByDescending<ContributorUiModel> { it.isLeadDev }.thenByDescending { it.contributions })
    }
}
