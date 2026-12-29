package dev.roxy.kryptonplayer.settings.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.navOptions
import dev.roxy.kryptonplayer.settings.screens.modules.ModulesScreen

const val modulesPreferencesNavigationRoute = "modules_preferences_route"

fun NavController.navigateToModules(navOptions: NavOptions? = navOptions { launchSingleTop = true }) {
    this.navigate(modulesPreferencesNavigationRoute, navOptions)
}

fun NavGraphBuilder.modulesScreen(onNavigateUp: () -> Unit) {
    settingsGridComposable(route = modulesPreferencesNavigationRoute) {
        ModulesScreen(onNavigateUp = onNavigateUp)
    }
}
