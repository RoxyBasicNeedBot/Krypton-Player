/*
 * Settings grid container-transform navigation wrapper ported from Mochy Music (GPL-3.0):
 * https://github.com/realidkroo/Mochy-Music (ui/screens/NavigationBuilder.kt)
 */
package dev.roxy.kryptonplayer.settings.navigation

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dev.roxy.kryptonplayer.core.ui.components.LocalNavAnimatedContentScope
import dev.roxy.kryptonplayer.core.ui.components.MochyContainerMotion
import dev.roxy.kryptonplayer.core.ui.components.SettingsGridTransition
import dev.roxy.kryptonplayer.core.ui.components.containerTransformTarget
import dev.roxy.kryptonplayer.core.ui.components.hasContainerTransformTarget
import dev.roxy.kryptonplayer.core.ui.components.prepareContainerTransformEnter
import dev.roxy.kryptonplayer.settings.composables.settings.SettingsGridCardCornerRadius

/**
 * Registers a Settings sub-page so it expands out of its tapped Grid card and shrinks cleanly back
 * into that exact card on Back (while keeping normal `MochyNavTransitions` when opened from
 * List view, Search, Quick Setup tips, or nested settings links).
 */
internal fun NavGraphBuilder.settingsGridComposable(
    route: String,
    content: @Composable AnimatedContentScope.(NavBackStackEntry) -> Unit,
) = composable(
    route = route,
    enterTransition = {
        val fromGrid = initialState.destination.route == settingsNavigationRoute &&
            SettingsGridTransition.claimForEntry(targetState, targetState.destination.route)
        if (!fromGrid) {
            null
        } else {
            val key = SettingsGridTransition.keyForEntry(targetState.id)
            if (prepareContainerTransformEnter(key, initialState.id, targetState.id)) {
                EnterTransition.None
            } else {
                MochyContainerMotion.coverFallbackEnter()
            }
        }
    },
    popExitTransition = {
        val toSettingsGrid = targetState.destination.route == settingsNavigationRoute &&
            SettingsGridTransition.keyForEntry(initialState.id) != null
        if (toSettingsGrid) {
            val key = SettingsGridTransition.keyForEntry(initialState.id)
            if (hasContainerTransformTarget(key, targetState.id)) {
                ExitTransition.None
            } else {
                MochyContainerMotion.coverFallbackPopExit()
            }
        } else {
            null
        }
    },
) { entry ->
    val resolvedRoute = entry.destination.route
    val gridTransformKey = remember(entry.id, resolvedRoute) {
        SettingsGridTransition.claimForEntry(entry, resolvedRoute)
        SettingsGridTransition.keyForEntry(entry.id)
    }
    CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
        if (gridTransformKey != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .containerTransformTarget(
                        key = gridTransformKey,
                        sourceCornerRadius = SettingsGridCardCornerRadius,
                        requireSource = true,
                    )
                    .background(MaterialTheme.colorScheme.background),
            ) {
                content(entry)
            }
        } else {
            content(entry)
        }
    }
}
