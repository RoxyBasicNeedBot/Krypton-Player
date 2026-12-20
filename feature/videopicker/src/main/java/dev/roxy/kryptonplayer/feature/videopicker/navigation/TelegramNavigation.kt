package dev.roxy.kryptonplayer.feature.videopicker.navigation

import android.net.Uri
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.roxy.kryptonplayer.core.ui.components.LocalNavAnimatedContentScope
import dev.roxy.kryptonplayer.core.ui.components.MochyContainerMotion
import dev.roxy.kryptonplayer.core.ui.components.containerTransformTarget
import dev.roxy.kryptonplayer.core.ui.components.hasContainerTransformTarget
import dev.roxy.kryptonplayer.core.ui.components.prepareContainerTransformEnter
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.TelegramRoute
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.ImageGalleryScreen
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

const val TELEGRAM_CLOUD_TRANSFORM_KEY = "telegram-cloud-button"
internal val TELEGRAM_CLOUD_BUTTON_CORNER_DP = 19.dp

@Serializable
object TelegramCloudRoute

@Serializable
data class ImageGalleryRoute(
    val itemsJson: String,
    val initialIndex: Int
)

@Serializable
data class ImageGalleryItem(
    val url: String,
    val name: String,
    val externalId: String?,
    val size: Long
)

fun NavController.navigateToTelegramCloud(navOptions: NavOptions? = null) {
    if (navOptions != null) {
        this.navigate(TelegramCloudRoute, navOptions)
    } else {
        this.navigate(TelegramCloudRoute) {
            launchSingleTop = true
            restoreState = true
        }
    }
}

fun NavController.navigateToImageGallery(itemsJson: String, initialIndex: Int, navOptions: NavOptions? = null) {
    this.navigate(ImageGalleryRoute(itemsJson, initialIndex), navOptions)
}

fun NavGraphBuilder.telegramCloudScreen(
    onNavigateUp: () -> Unit,
    onPlayVideo: (uri: Uri, title: String, roomId: String?, token: String?) -> Unit,
    onImageClick: (images: List<dev.roxy.kryptonplayer.core.model.Video>, initialIndex: Int) -> Unit,
    onReelsClick: (videos: List<dev.roxy.kryptonplayer.core.model.Video>, startIndex: Int, playlistKey: String) -> Unit
) {
    composable<TelegramCloudRoute>(
        enterTransition = {
            if (initialState.destination.hasRoute<MediaPickerRoute>() &&
                prepareContainerTransformEnter(TELEGRAM_CLOUD_TRANSFORM_KEY, initialState.id, targetState.id)
            ) {
                EnterTransition.None
            } else {
                MochyContainerMotion.coverFallbackEnter()
            }
        },
        popExitTransition = {
            if (targetState.destination.hasRoute<MediaPickerRoute>() &&
                hasContainerTransformTarget(TELEGRAM_CLOUD_TRANSFORM_KEY, targetState.id)
            ) {
                ExitTransition.None
            } else {
                MochyContainerMotion.coverFallbackPopExit()
            }
        },
    ) {
        CompositionLocalProvider(LocalNavAnimatedContentScope provides this) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .containerTransformTarget(
                        key = TELEGRAM_CLOUD_TRANSFORM_KEY,
                        sourceCornerRadius = TELEGRAM_CLOUD_BUTTON_CORNER_DP,
                        requireSource = true,
                    )
                    .background(MaterialTheme.colorScheme.background),
            ) {
                TelegramRoute(
                    onNavigateUp = onNavigateUp,
                    onPlayVideo = onPlayVideo,
                    onImageClick = onImageClick,
                    onReelsClick = onReelsClick
                )
            }
        }
    }
}


fun NavGraphBuilder.imageGalleryScreen(
    onNavigateUp: () -> Unit,
    onDownload: (ImageGalleryItem) -> Unit
) {
    composable<ImageGalleryRoute> { backStackEntry ->
        val route: ImageGalleryRoute = backStackEntry.toRoute()
        val items = remember(route.itemsJson) {
            try {
                val decodedJson = String(android.util.Base64.decode(route.itemsJson, android.util.Base64.URL_SAFE))
                Json.decodeFromString<List<ImageGalleryItem>>(decodedJson)
            } catch (e: Exception) {
                emptyList()
            }
        }
        ImageGalleryScreen(
            items = items,
            initialIndex = route.initialIndex,
            onNavigateUp = onNavigateUp,
            onDownload = onDownload
        )
    }
}
