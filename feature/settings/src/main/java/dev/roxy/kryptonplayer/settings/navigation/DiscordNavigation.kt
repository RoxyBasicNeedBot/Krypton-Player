package dev.roxy.kryptonplayer.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.navOptions
import dev.roxy.kryptonplayer.settings.screens.discord.DiscordPreferencesScreen

const val discordPreferencesNavigationRoute = "discord_preferences_route"

fun NavController.navigateToDiscordPreferences(
    navOptions: NavOptions? = navOptions { launchSingleTop = true },
) {
    this.navigate(discordPreferencesNavigationRoute, navOptions)
}

fun NavGraphBuilder.discordPreferencesScreen(
    onNavigateUp: () -> Unit,
) {
    composable(route = discordPreferencesNavigationRoute) {
        DiscordPreferencesScreen(
            onNavigateUp = onNavigateUp,
        )
    }
}
