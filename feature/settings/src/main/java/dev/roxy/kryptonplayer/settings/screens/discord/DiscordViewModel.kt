package dev.roxy.kryptonplayer.settings.screens.discord

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.data.discord.DiscordAuthManager
import dev.roxy.kryptonplayer.core.data.discord.DiscordLoginState
import dev.roxy.kryptonplayer.core.data.discord.DiscordPresenceManager
import dev.roxy.kryptonplayer.core.data.discord.DiscordProfile
import dev.roxy.kryptonplayer.core.data.discord.NowPlayingVideo
import dev.roxy.kryptonplayer.core.data.discord.PresenceConnection
import dev.roxy.kryptonplayer.core.data.discord.PresenceDiagnostics
import dev.roxy.kryptonplayer.core.data.discord.PresenceSettings
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DiscordViewModel @Inject constructor(
    private val authManager: DiscordAuthManager,
    private val presenceManager: DiscordPresenceManager,
) : ViewModel() {

    val signedIn: StateFlow<Boolean> = authManager.signedIn
    val profile: StateFlow<DiscordProfile?> = authManager.profile
    val loginState: StateFlow<DiscordLoginState> = authManager.loginState
    val connection: StateFlow<PresenceConnection> = presenceManager.connection
    val nowPlaying: StateFlow<NowPlayingVideo?> = presenceManager.nowPlaying
    val settings: StateFlow<PresenceSettings> = presenceManager.settings
    val diagnostics: StateFlow<PresenceDiagnostics> = presenceManager.diagnostics

    val isOAuthConfigured: Boolean
        get() = authManager.isOAuthConfigured

    val effectiveClientId: String
        get() = authManager.effectiveClientId()

    fun redirectUriFor(clientIdOverride: String? = null): String =
        authManager.currentRedirectUri(clientIdOverride)

    fun editSettings(transform: PresenceSettings.() -> PresenceSettings) {
        presenceManager.updateSettings(transform)
    }

    fun sendTestPresence(): String = presenceManager.sendTestPresence()

    fun buildAuthorizeUri(clientIdOverride: String? = null): Uri? =
        authManager.buildAuthorizeUri(clientIdOverride)

    fun saveClientId(clientId: String) {
        val cleaned = clientId.trim().filter(Char::isDigit)
        authManager.updateCustomClientId(cleaned)
        presenceManager.updateSettings { copy(customClientId = cleaned) }
    }

    suspend fun connectWithToken(rawToken: String): Result<DiscordProfile> =
        authManager.connectWithToken(rawToken)

    fun cancelWaiting() = authManager.cancelWaiting()

    fun dismissError() = authManager.dismissError()

    fun refreshProfile() {
        viewModelScope.launch {
            authManager.refreshProfile()
        }
    }

    fun logOut() {
        viewModelScope.launch(NonCancellable) {
            authManager.logOut()
        }
    }
}
