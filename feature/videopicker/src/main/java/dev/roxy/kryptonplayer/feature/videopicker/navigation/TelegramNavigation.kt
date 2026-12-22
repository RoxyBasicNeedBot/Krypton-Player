package dev.roxy.kryptonplayer.feature.videopicker.navigation

import android.net.Uri
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.remember
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.TelegramRoute
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.ImageGalleryScreen
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// Subtle rise + scale curve matching NetworkStreamSheet's fallback open/close feel (0.88f -> 1f, ~42.dp lift)
private val TelegramEnterEasing = CubicBezierEasing(0.20f, 0.0f, 0.0f, 1.0f)
private const val TELEGRAM_OPEN_MILLIS = 260
private const val TELEGRAM_CLOSE_MILLIS = 210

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
            fadeIn(tween(180, easing = FastOutSlowInEasing)) +
                scaleIn(
                    animationSpec = tween(TELEGRAM_OPEN_MILLIS, easing = TelegramEnterEasing),
                    initialScale = 0.88f,
                ) +
                slideInVertically(
                    animationSpec = tween(TELEGRAM_OPEN_MILLIS, easing = TelegramEnterEasing),
                    initialOffsetY = { (it * 0.055f).toInt() },
                )
        },
        popExitTransition = {
            fadeOut(tween(150, easing = FastOutSlowInEasing)) +
                scaleOut(
                    animationSpec = tween(TELEGRAM_CLOSE_MILLIS, easing = TelegramEnterEasing),
                    targetScale = 0.90f,
                ) +
                slideOutVertically(
                    animationSpec = tween(TELEGRAM_CLOSE_MILLIS, easing = TelegramEnterEasing),
                    targetOffsetY = { (it * 0.045f).toInt() },
                )
        },
    ) {
        TelegramRoute(
            onNavigateUp = onNavigateUp,
            onPlayVideo = onPlayVideo,
            onImageClick = onImageClick,
            onReelsClick = onReelsClick
        )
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
