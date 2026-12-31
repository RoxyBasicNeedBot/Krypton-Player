// Ported & adapted from Mochy Music v10.6.7 (079c5e5d), GPL-3.0:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.settings.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.navOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.settings.screens.modules.ModuleBrowserScreen
import dev.roxy.kryptonplayer.settings.screens.modules.ModuleCategoryScreen
import dev.roxy.kryptonplayer.settings.screens.modules.ModuleDetailScreen
import dev.roxy.kryptonplayer.settings.screens.modules.ModulesScreen

const val modulesPreferencesNavigationRoute = "modules_preferences_route"
const val moduleBrowserNavigationRoute = "modules_browser_route"
const val moduleCategoryNavigationRoute = "modules_category_route"
const val moduleDetailNavigationRoute = "module_detail_route"

/**
 * Safely hands off incoming shared/opened `.zip` module `content://` URIs from MainActivity
 * to ModulesScreen -> FindModulesSheet without putting raw URIs inside Navigation route strings.
 */
object PendingModuleImport {
    private val _pendingUri = MutableStateFlow<Uri?>(null)
    val pendingUri: StateFlow<Uri?> = _pendingUri.asStateFlow()

    fun enqueue(uri: Uri) {
        _pendingUri.value = uri
    }

    fun consume(): Uri? = _pendingUri.getAndUpdate { null }
}

private const val CategoryArg = "category"
private const val ModuleIdArg = "moduleId"

fun NavController.navigateToModules(
    navOptions: NavOptions? = navOptions { launchSingleTop = true },
) {
    this.navigate(modulesPreferencesNavigationRoute, navOptions)
}

fun NavController.navigateToModuleCategory(category: String) {
    this.navigate("$moduleCategoryNavigationRoute/$category")
}

fun NavController.navigateToModuleBrowser() {
    this.navigate(moduleBrowserNavigationRoute) { launchSingleTop = true }
}

fun NavController.navigateToModuleDetail(moduleId: String) {
    this.navigate("$moduleDetailNavigationRoute/${Uri.encode(moduleId)}")
}

fun NavGraphBuilder.modulesScreen(
    onNavigateUp: () -> Unit,
    onCategoryClick: (String) -> Unit,
    onModuleClick: (String) -> Unit,
    onStoreClick: () -> Unit = {},
) {
    settingsGridComposable(route = modulesPreferencesNavigationRoute) {
        ModulesScreen(
            onNavigateUp = onNavigateUp,
            onCategoryClick = onCategoryClick,
            onModuleClick = onModuleClick,
            onStoreClick = onStoreClick,
        )
    }
}

fun NavGraphBuilder.moduleBrowserScreen(
    onNavigateUp: () -> Unit,
    onModuleInstalled: (String) -> Unit,
) {
    composable(route = moduleBrowserNavigationRoute) {
        ModuleBrowserScreen(
            onNavigateUp = onNavigateUp,
            onModuleInstalled = onModuleInstalled,
        )
    }
}

fun NavGraphBuilder.moduleCategoryScreen(
    onNavigateUp: () -> Unit,
    onModuleClick: (String) -> Unit,
) {
    composable(
        route = "$moduleCategoryNavigationRoute/{$CategoryArg}",
        arguments = listOf(
            navArgument(CategoryArg) { type = NavType.StringType },
        ),
    ) { entry ->
        val rawCategory = entry.arguments?.getString(CategoryArg)
        val category = KryptonModuleCategory.parse(rawCategory)
        ModuleCategoryScreen(
            category = category,
            onNavigateUp = onNavigateUp,
            onModuleClick = onModuleClick,
        )
    }
}

fun NavGraphBuilder.moduleDetailScreen(
    onNavigateUp: () -> Unit,
) {
    composable(
        route = "$moduleDetailNavigationRoute/{$ModuleIdArg}",
        arguments = listOf(
            navArgument(ModuleIdArg) { type = NavType.StringType },
        ),
    ) { entry ->
        val moduleId = entry.arguments?.getString(ModuleIdArg).orEmpty()
        ModuleDetailScreen(
            moduleId = moduleId,
            onNavigateUp = onNavigateUp,
        )
    }
}
