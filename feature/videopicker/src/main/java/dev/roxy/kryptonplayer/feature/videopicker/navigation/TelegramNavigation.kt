package dev.roxy.kryptonplayer.feature.videopicker.navigation

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.TelegramRoute
import dev.roxy.kryptonplayer.feature.videopicker.screens.telegram.ImageGalleryScreen
import kotlinx.serialization.Serializable

import kotlinx.serialization.json.Json
import androidx.compose.runtime.remember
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

object ImageGallerySessionStore {
    private const val MAX_SESSIONS = 4
    private const val REF_PREFIX = "ref:"
    private val lock = Any()
    private val sessions = LinkedHashMap<String, List<ImageGalleryItem>>(MAX_SESSIONS + 1, 0.75f, true)

    fun put(items: List<ImageGalleryItem>): String {
        val key = java.util.UUID.randomUUID().toString()
        synchronized(lock) {
            sessions[key] = items
            while (sessions.size > MAX_SESSIONS) {
                val eldest = sessions.entries.firstOrNull()?.key ?: break
                sessions.remove(eldest)
            }
        }
        return "$REF_PREFIX$key"
    }

    fun resolve(routePayload: String): List<ImageGalleryItem> {
        if (routePayload.startsWith(REF_PREFIX)) {
            val key = routePayload.removePrefix(REF_PREFIX)
            return synchronized(lock) { sessions[key] }.orEmpty()
        }
        return try {
            val decodedJson = String(android.util.Base64.decode(routePayload, android.util.Base64.URL_SAFE))
            Json.decodeFromString<List<ImageGalleryItem>>(decodedJson)
        } catch (_: Exception) {
            emptyList()
        }
    }
}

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
    composable<TelegramCloudRoute> {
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
            ImageGallerySessionStore.resolve(route.itemsJson)
        }
        ImageGalleryScreen(
            items = items,
            initialIndex = route.initialIndex,
            onNavigateUp = onNavigateUp,
            onDownload = onDownload
        )
    }
}
