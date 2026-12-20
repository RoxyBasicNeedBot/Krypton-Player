package dev.roxy.kryptonplayer.settings.navigation

import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.navOptions
import dev.roxy.kryptonplayer.core.ui.components.LocalNavAnimatedContentScope
import dev.roxy.kryptonplayer.core.ui.components.MochyContainerMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyRecedeDimBox
import dev.roxy.kryptonplayer.core.ui.components.MochyRecedeDimRegistry
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.settings.Setting
import dev.roxy.kryptonplayer.settings.SettingsScreen

const val settingsNavigationRoute = "settings_route"

fun NavController.navigateToSettings(navOptions: NavOptions? = navOptions { launchSingleTop = true }) {
    this.navigate(settingsNavigationRoute, navOptions)
}

fun NavGraphBuilder.settingsScreen(
    onNavigateUp: () -> Unit,
    onItemClick: (Setting) -> Unit,
    onNavigateToHome: () -> Unit = onNavigateUp,
    onNavigateToExplore: () -> Unit = onNavigateUp,
    onSearchClick: () -> Unit = {},
) {
    composable(
        route = settingsNavigationRoute,
        // Exact Mochy Music Grid behavior: tapping a Grid card sinks All Settings back to 0.92f
        // and dims it smoothly; List View, Search, Tips, and Hub keep normal slide/fade navigation.
        exitTransition = {
            if (SettingsGridTransition.claimForEntry(targetState, targetState.destination.route)) {
                MochyRecedeDimRegistry.mark(initialState.id)
                scaleOut(MochyContainerMotion.HomeRecedeSpring, targetScale = 0.92f)
            } else {
                MochyRecedeDimRegistry.clear(initialState.id)
                null
            }
        },
        popEnterTransition = {
            if (SettingsGridTransition.keyForEntry(initialState.id) != null) {
                MochyRecedeDimRegistry.mark(targetState.id)
                scaleIn(MochyContainerMotion.HomeReturnEase, initialScale = 0.92f)
            } else {
                MochyRecedeDimRegistry.clear(targetState.id)
                null
            }
        },
    ) { entry ->
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            MochyRecedeDimBox(
                entryId = entry.id,
                scope = this,
                dimColor = Color.Black,
            ) {
                SettingsScreen(
                    onNavigateUp = onNavigateUp,
                    onItemClick = onItemClick,
                    onNavigateToHome = onNavigateToHome,
                    onNavigateToExplore = onNavigateToExplore,
                    onSearchClick = onSearchClick,
                )
            }
        }
    }
}
