package dev.roxy.kryptonplayer.discord

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.roxy.kryptonplayer.MainActivity
import dev.roxy.kryptonplayer.core.data.discord.DiscordAuthManager

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DiscordAuthEntryPoint {
    fun discordAuthManager(): DiscordAuthManager
}

/**
 * Receives Discord's OAuth2 PKCE browser redirect and restores MainActivity to foreground.
 */
class DiscordLoginActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(incoming: Intent?) {
        incoming?.data?.let { redirectUri ->
            EntryPointAccessors
                .fromApplication(applicationContext, DiscordAuthEntryPoint::class.java)
                .discordAuthManager()
                .handleRedirect(redirectUri)
        }
        startActivity(
            Intent(this, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            ),
        )
        finish()
    }
}
