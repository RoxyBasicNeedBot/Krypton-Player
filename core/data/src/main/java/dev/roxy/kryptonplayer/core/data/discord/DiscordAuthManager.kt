package dev.roxy.kryptonplayer.core.data.discord

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.google.gson.JsonParser
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.data.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.MessageDigest
import java.security.SecureRandom
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages Discord authentication via OAuth2 PKCE (no embedded client secret required)
 * and direct session token fallback for self-configured power users.
 */
@Singleton
class DiscordAuthManager @Inject constructor(
    @ApplicationContext private val context: Context,
    @ApplicationScope private val applicationScope: CoroutineScope,
    private val http: DiscordHttpClient,
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val refreshMutex = Mutex()
    private val random = SecureRandom()

    private val _loginState = MutableStateFlow<DiscordLoginState>(DiscordLoginState.Idle)
    val loginState: StateFlow<DiscordLoginState> = _loginState.asStateFlow()

    private val _signedIn = MutableStateFlow(false)
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    private val _profile = MutableStateFlow<DiscordProfile?>(null)
    val profile: StateFlow<DiscordProfile?> = _profile.asStateFlow()

    private val _authMode = MutableStateFlow<DiscordAuthMode?>(null)
    val authMode: StateFlow<DiscordAuthMode?> = _authMode.asStateFlow()

    private val _grantedScopes = MutableStateFlow<String?>(null)
    val grantedScopes: StateFlow<String?> = _grantedScopes.asStateFlow()

    val hasSocialPresenceScope: Boolean
        get() = _grantedScopes.value
            ?.split(WHITESPACE_REGEX)
            ?.any { it == SOCIAL_PRESENCE_SCOPE } == true

    init {
        val hasToken = !prefs.getString(KEY_ACCESS_TOKEN, null).isNullOrBlank()
        _signedIn.value = hasToken
        _authMode.value = if (hasToken) {
            DiscordAuthMode.fromWire(prefs.getString(KEY_AUTH_MODE, null))
        } else {
            null
        }
        _grantedScopes.value = if (hasToken) {
            prefs.getString(KEY_GRANTED_SCOPES, null)?.trim()?.takeIf { it.isNotEmpty() }
        } else {
            null
        }
        _profile.value = DiscordProfile.fromJsonString(prefs.getString(KEY_PROFILE_JSON, null))
    }

    /** Returns the active Discord Application Client ID (override, build-time config, or token-bound ID). */
    fun effectiveClientId(): String {
        val overrideId = prefs.getString(KEY_CLIENT_ID_OVERRIDE, null)?.trim().orEmpty()
        val builtIn = BuildConfig.DISCORD_CLIENT_ID.trim()
        val tokenBound = prefs.getString(KEY_TOKEN_CLIENT_ID, null)?.trim().orEmpty()
        return when {
            overrideId.isNotBlank() -> overrideId
            builtIn.isNotBlank() -> builtIn
            else -> tokenBound
        }
    }

    val isOAuthConfigured: Boolean
        get() = effectiveClientId().isNotBlank()

    fun redirectUriFor(clientId: String): String {
        return if (clientId == BuildConfig.DISCORD_CLIENT_ID.trim() && BuildConfig.DISCORD_CLIENT_ID.isNotBlank()) {
            "discord-$clientId:/authorize/callback"
        } else {
            CUSTOM_CALLBACK_URI
        }
    }

    fun currentRedirectUri(clientIdOverride: String? = null): String {
        val id = clientIdOverride?.trim()?.ifBlank { null } ?: effectiveClientId()
        return redirectUriFor(id)
    }

    fun updateCustomClientId(clientId: String) {
        val cleaned = clientId.trim().filter { it.isDigit() }
        prefs.edit().putString(KEY_CLIENT_ID_OVERRIDE, cleaned).apply()
    }

    fun buildAuthorizeUri(clientIdOverride: String? = null): Uri? {
        if (!clientIdOverride.isNullOrBlank()) {
            updateCustomClientId(clientIdOverride)
        }
        val clientId = effectiveClientId()
        if (clientId.isBlank()) {
            _loginState.value = DiscordLoginState.Failed(
                "Add a Discord Application Client ID or sign in directly with a session token.",
            )
            return null
        }

        val state = randomCode(24)
        val verifier = randomCode(64)
        val redirectUri = redirectUriFor(clientId)
        prefs.edit()
            .putString(KEY_OAUTH_STATE, "${System.currentTimeMillis()}|$state")
            .putString(KEY_OAUTH_VERIFIER, verifier)
            .putString(KEY_OAUTH_CLIENT_ID, clientId)
            .putString(KEY_OAUTH_REDIRECT_URI, redirectUri)
            .commit()

        _loginState.value = DiscordLoginState.InBrowser
        return Uri.parse("https://discord.com/oauth2/authorize").buildUpon()
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("redirect_uri", redirectUri)
            .appendQueryParameter("scope", OAUTH_SCOPES)
            .appendQueryParameter("state", state)
            .appendQueryParameter("code_challenge", sha256Base64Url(verifier))
            .appendQueryParameter("code_challenge_method", "S256")
            .build()
    }

    fun handleRedirect(redirect: Uri) {
        applicationScope.launch(Dispatchers.IO) {
            finishOAuth(redirect)
        }
    }

    suspend fun finishOAuth(redirect: Uri) {
        val rawState = prefs.getString(KEY_OAUTH_STATE, null)
        val verifier = prefs.getString(KEY_OAUTH_VERIFIER, null)
        val clientId = prefs.getString(KEY_OAUTH_CLIENT_ID, null)?.ifBlank { null } ?: effectiveClientId()
        val redirectUri = prefs.getString(KEY_OAUTH_REDIRECT_URI, null)?.ifBlank { null } ?: redirectUriFor(clientId)

        prefs.edit()
            .remove(KEY_OAUTH_STATE)
            .remove(KEY_OAUTH_VERIFIER)
            .remove(KEY_OAUTH_CLIENT_ID)
            .remove(KEY_OAUTH_REDIRECT_URI)
            .apply()

        val (savedAtMs, expectedState) = parsePendingState(rawState)
        val returnedState = redirect.getQueryParameter("state")
        val isFresh = savedAtMs == 0L || (System.currentTimeMillis() - savedAtMs) <= OAUTH_STATE_TTL_MS
        val stateMatches = expectedState != null &&
            returnedState != null &&
            MessageDigest.isEqual(
                expectedState.toByteArray(Charsets.UTF_8),
                returnedState.toByteArray(Charsets.UTF_8),
            )

        if (!stateMatches || verifier.isNullOrBlank() || !isFresh) {
            _loginState.value = DiscordLoginState.Failed(
                "Sign-in verification expired or didn't match. Please try connecting again.",
            )
            return
        }

        val code = redirect.getQueryParameter("code")
        if (code.isNullOrBlank()) {
            val errorParam = redirect.getQueryParameter("error")?.trim().orEmpty()
            val errorDesc = redirect.getQueryParameter("error_description")?.trim().orEmpty()
            val message = when {
                errorParam == "access_denied" ->
                    "Discord sign-in was cancelled before granting permission."
                errorParam == "invalid_scope" ->
                    "Enable Discord Social SDK → Getting Started in Developer Portal to allow Rich Presence ($errorParam${if (errorDesc.isNotBlank()) ": $errorDesc" else ""})."
                errorParam == "unauthorized_client" ->
                    "Turn ON Public Client under OAuth2 → General in Discord Developer Portal ($errorParam)."
                errorParam == "invalid_request" && errorDesc.contains("redirect", ignoreCase = true) ->
                    "Redirect URI mismatch. Add exactly: $redirectUri ($errorDesc)"
                errorParam.isNotBlank() && errorDesc.isNotBlank() ->
                    "Discord rejected sign-in ($errorParam): $errorDesc"
                errorParam.isNotBlank() ->
                    "Discord rejected sign-in ($errorParam)."
                else ->
                    "Discord returned no auth code. Verify Public Client is ON, Redirect URI is $redirectUri, and Discord Social SDK is enabled."
            }
            _loginState.value = DiscordLoginState.Failed(message)
            return
        }

        _loginState.value = DiscordLoginState.Finishing
        try {
            val tokenReply = http.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to clientId,
                    "grant_type" to "authorization_code",
                    "code" to code,
                    "redirect_uri" to redirectUri,
                    "code_verifier" to verifier,
                ),
            )
            check(tokenReply.ok) {
                "Token exchange failed (HTTP ${tokenReply.code}): ${PresenceDiagnostics.sanitizeText(tokenReply.body)}"
            }
            val accessToken = persistOAuthTokens(tokenReply.body, clientIdUsed = clientId)
            val fetchedProfile = fetchAndCacheProfile("Bearer $accessToken")
            _profile.value = fetchedProfile
            _signedIn.value = true
            _loginState.value = DiscordLoginState.Idle
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _loginState.value = DiscordLoginState.Failed(
                e.message ?: "Could not finish Discord sign-in. Check your network connection.",
            )
        }
    }

    /** Connects directly with an already-issued OAuth or user RPC token after verifying `/users/@me`. */
    suspend fun connectWithToken(rawInput: String): Result<DiscordProfile> {
        val cleaned = rawInput.trim()
            .removeSurrounding("\"")
            .removePrefix("Bearer ")
            .trim()
        if (cleaned.length < 20) {
            return Result.failure(IllegalArgumentException("Token appears too short."))
        }

        _loginState.value = DiscordLoginState.Finishing
        return try {
            // Try direct authorization first, then Bearer if an OAuth access token was pasted.
            var mode = DiscordAuthMode.DIRECT_TOKEN
            var meReply = http.get("/users/@me", cleaned)
            if (meReply.code == 401) {
                val bearerReply = http.get("/users/@me", "Bearer $cleaned")
                if (bearerReply.ok) {
                    mode = DiscordAuthMode.OAUTH_BEARER
                    meReply = bearerReply
                }
            }
            if (!meReply.ok) {
                val msg = "Discord rejected token (HTTP ${meReply.code})."
                _loginState.value = DiscordLoginState.Failed(msg)
                return Result.failure(IllegalStateException(msg))
            }

            val authHeader = formatAuthHeader(cleaned, mode)
            val extraProfileBody = runCatching {
                val parsed = JsonParser.parseString(meReply.body).asJsonObject
                val id = parsed.optString("id") ?: return@runCatching null
                val res = http.get("/users/$id/profile", authHeader)
                if (res.ok) res.body else null
            }.getOrNull()

            val profile = DiscordProfile.fromApiResponses(meReply.body, extraProfileBody)
            prefs.edit()
                .putString(KEY_ACCESS_TOKEN, cleaned)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_GRANTED_SCOPES)
                .remove(KEY_TOKEN_CLIENT_ID)
                .putLong(KEY_TOKEN_EXPIRES_AT, 0L)
                .putString(KEY_AUTH_MODE, mode.wireName)
                .putString(KEY_PROFILE_JSON, profile.toJsonString())
                .apply()

            _authMode.value = mode
            _grantedScopes.value = null
            _profile.value = profile
            _signedIn.value = true
            _loginState.value = DiscordLoginState.Idle
            Result.success(profile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message ?: "Failed to connect to Discord."
            _loginState.value = DiscordLoginState.Failed(msg)
            Result.failure(e)
        }
    }

    fun cancelWaiting() {
        if (_loginState.value == DiscordLoginState.InBrowser) {
            _loginState.value = DiscordLoginState.Idle
            prefs.edit()
                .remove(KEY_OAUTH_STATE)
                .remove(KEY_OAUTH_VERIFIER)
                .remove(KEY_OAUTH_CLIENT_ID)
                .remove(KEY_OAUTH_REDIRECT_URI)
                .apply()
        }
    }

    fun dismissError() {
        if (_loginState.value is DiscordLoginState.Failed) {
            _loginState.value = DiscordLoginState.Idle
        }
    }

    suspend fun currentAuthHeader(): Pair<String, DiscordAuthMode>? {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return null
        val mode = DiscordAuthMode.fromWire(prefs.getString(KEY_AUTH_MODE, null))
        if (mode == DiscordAuthMode.OAUTH_BEARER) {
            val expiresAt = prefs.getLong(KEY_TOKEN_EXPIRES_AT, 0L)
            if (expiresAt > 0L && System.currentTimeMillis() >= expiresAt - RENEW_EARLY_MS) {
                val renewed = renew(token) ?: return null
                return "Bearer $renewed" to DiscordAuthMode.OAUTH_BEARER
            }
        }
        return formatAuthHeader(token, mode) to mode
    }

    suspend fun renew(rejectedToken: String): String? = refreshMutex.withLock {
        val current = prefs.getString(KEY_ACCESS_TOKEN, null)?.takeIf { it.isNotBlank() } ?: return@withLock null
        val mode = DiscordAuthMode.fromWire(prefs.getString(KEY_AUTH_MODE, null))
        if (mode != DiscordAuthMode.OAUTH_BEARER) return@withLock null
        if (current != rejectedToken && "Bearer $current" != rejectedToken) return@withLock current

        val refreshToken = prefs.getString(KEY_REFRESH_TOKEN, null)?.takeIf { it.isNotBlank() }
            ?: return@withLock null.also { clearSession() }
        val clientId = prefs.getString(KEY_TOKEN_CLIENT_ID, null)?.trim()?.ifBlank { null }
            ?: effectiveClientId()
        if (clientId.isBlank()) return@withLock current

        val reply = try {
            http.postForm(
                "/oauth2/token",
                mapOf(
                    "client_id" to clientId,
                    "grant_type" to "refresh_token",
                    "refresh_token" to refreshToken,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return@withLock current
        }

        when {
            reply.ok -> persistOAuthTokens(reply.body, clientIdUsed = clientId)
            reply.code in 400..401 -> null.also { clearSession() }
            else -> current
        }
    }

    suspend fun refreshProfile() {
        val (header, _) = currentAuthHeader() ?: return
        runCatching { fetchAndCacheProfile(header) }
            .onSuccess { _profile.value = it }
    }

    suspend fun logOut() {
        val token = prefs.getString(KEY_ACCESS_TOKEN, null)
        val refresh = prefs.getString(KEY_REFRESH_TOKEN, null)
        val mode = DiscordAuthMode.fromWire(prefs.getString(KEY_AUTH_MODE, null))
        val clientId = prefs.getString(KEY_TOKEN_CLIENT_ID, null)?.trim()?.ifBlank { null }
            ?: effectiveClientId()
        clearSession()

        if (mode == DiscordAuthMode.OAUTH_BEARER && clientId.isNotBlank()) {
            if (!refresh.isNullOrBlank()) {
                runCatching {
                    http.postForm(
                        "/oauth2/token/revoke",
                        mapOf("client_id" to clientId, "token" to refresh, "token_type_hint" to "refresh_token"),
                    )
                }
            }
            if (!token.isNullOrBlank()) {
                runCatching {
                    http.postForm(
                        "/oauth2/token/revoke",
                        mapOf("client_id" to clientId, "token" to token, "token_type_hint" to "access_token"),
                    )
                }
            }
        }
    }

    private suspend fun fetchAndCacheProfile(authHeader: String): DiscordProfile {
        val me = http.get("/users/@me", authHeader)
        check(me.ok) { "Discord rejected account lookup (HTTP ${me.code})" }
        val meObj = JsonParser.parseString(me.body).asJsonObject
        val id = meObj.optString("id") ?: error("Discord profile missing user id")
        val extraBody = runCatching {
            val res = http.get("/users/$id/profile", authHeader)
            if (res.ok) res.body else null
        }.getOrNull()
        val parsed = DiscordProfile.fromApiResponses(me.body, extraBody)
        prefs.edit().putString(KEY_PROFILE_JSON, parsed.toJsonString()).apply()
        return parsed
    }

    private fun persistOAuthTokens(body: String, clientIdUsed: String = ""): String {
        val obj = JsonParser.parseString(body).asJsonObject
        val access = obj.optString("access_token")?.takeIf { it.isNotBlank() }
            ?: error("Discord response missing access_token")
        val refresh = obj.optString("refresh_token")
        val scope = obj.optString("scope")?.trim()?.takeIf { it.isNotEmpty() }
        val expiresInSec = obj.get("expires_in")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
        val expiresAt = if (expiresInSec > 0L) System.currentTimeMillis() + expiresInSec * 1000L else 0L

        prefs.edit().apply {
            putString(KEY_ACCESS_TOKEN, access)
            if (!refresh.isNullOrBlank()) putString(KEY_REFRESH_TOKEN, refresh)
            if (!scope.isNullOrBlank()) putString(KEY_GRANTED_SCOPES, scope)
            if (clientIdUsed.isNotBlank()) putString(KEY_TOKEN_CLIENT_ID, clientIdUsed)
            putLong(KEY_TOKEN_EXPIRES_AT, expiresAt)
            putString(KEY_AUTH_MODE, DiscordAuthMode.OAUTH_BEARER.wireName)
        }.apply()
        _authMode.value = DiscordAuthMode.OAUTH_BEARER
        if (!scope.isNullOrBlank()) {
            _grantedScopes.value = scope
        }
        return access
    }

    private fun clearSession() {
        prefs.edit()
            .remove(KEY_ACCESS_TOKEN)
            .remove(KEY_REFRESH_TOKEN)
            .remove(KEY_TOKEN_EXPIRES_AT)
            .remove(KEY_PROFILE_JSON)
            .remove(KEY_AUTH_MODE)
            .remove(KEY_GRANTED_SCOPES)
            .remove(KEY_TOKEN_CLIENT_ID)
            .apply()
        _signedIn.value = false
        _authMode.value = null
        _grantedScopes.value = null
        _profile.value = null
        _loginState.value = DiscordLoginState.Idle
    }

    private fun formatAuthHeader(rawToken: String, mode: DiscordAuthMode): String =
        if (mode == DiscordAuthMode.OAUTH_BEARER) "Bearer $rawToken" else rawToken

    private fun randomCode(length: Int): String {
        val chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        return buildString(length) {
            repeat(length) {
                append(chars[random.nextInt(chars.length)])
            }
        }
    }

    private fun sha256Base64Url(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
        return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun parsePendingState(raw: String?): Pair<Long, String?> {
        if (raw.isNullOrBlank()) return 0L to null
        val sep = raw.indexOf('|')
        if (sep <= 0) return 0L to raw
        val ts = raw.substring(0, sep).toLongOrNull() ?: return 0L to raw
        val state = raw.substring(sep + 1).takeIf { it.isNotEmpty() } ?: return 0L to null
        return ts to state
    }

    companion object {
        const val CUSTOM_CALLBACK_URI = "kryptonplayer://discord/callback"
        private const val PREFS_NAME = "krypton_discord_auth_prefs"
        private const val KEY_ACCESS_TOKEN = "access_token"
        private const val KEY_REFRESH_TOKEN = "refresh_token"
        private const val KEY_TOKEN_EXPIRES_AT = "token_expires_at"
        private const val KEY_AUTH_MODE = "auth_mode"
        private const val KEY_GRANTED_SCOPES = "granted_scopes"
        private const val KEY_TOKEN_CLIENT_ID = "token_client_id"
        private const val KEY_PROFILE_JSON = "profile_json"
        private const val KEY_CLIENT_ID_OVERRIDE = "client_id_override"
        private const val KEY_OAUTH_STATE = "oauth_state"
        private const val KEY_OAUTH_VERIFIER = "oauth_verifier"
        private const val KEY_OAUTH_CLIENT_ID = "oauth_client_id"
        private const val KEY_OAUTH_REDIRECT_URI = "oauth_redirect_uri"

        const val SOCIAL_PRESENCE_SCOPE = "sdk.social_layer_presence"
        private const val OAUTH_SCOPES = "openid identify $SOCIAL_PRESENCE_SCOPE"
        private val WHITESPACE_REGEX = Regex("\\s+")
        private const val RENEW_EARLY_MS = 10 * 60_000L
        private const val OAUTH_STATE_TTL_MS = 15 * 60_000L
    }
}
