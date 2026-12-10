package dev.roxy.kryptonplayer.navigation

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.navigation
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.roxy.kryptonplayer.core.common.extensions.safeQueryParameter
import dev.roxy.kryptonplayer.core.data.archive.SafeZipExtractor
import dev.roxy.kryptonplayer.core.data.telegram.TelegramBotPayloadRouter
import dev.roxy.kryptonplayer.core.data.torrent.LocalExportResult
import dev.roxy.kryptonplayer.core.data.torrent.LocalStorageMediaExporter
import dev.roxy.kryptonplayer.feature.player.PlayerActivity
import dev.roxy.kryptonplayer.feature.player.ReelsActivity
import dev.roxy.kryptonplayer.feature.player.model.ReelItem
import dev.roxy.kryptonplayer.feature.player.utils.PlayerApi
import dev.roxy.kryptonplayer.feature.videopicker.navigation.MediaPickerRoute
import dev.roxy.kryptonplayer.feature.videopicker.navigation.mediaPickerScreen
import dev.roxy.kryptonplayer.feature.videopicker.navigation.navigateToMediaPickerScreen
import dev.roxy.kryptonplayer.feature.videopicker.navigation.navigateToSearch
import dev.roxy.kryptonplayer.feature.videopicker.navigation.searchScreen
import dev.roxy.kryptonplayer.feature.videopicker.navigation.telegramCloudScreen
import dev.roxy.kryptonplayer.feature.videopicker.navigation.navigateToTelegramCloud
import dev.roxy.kryptonplayer.feature.videopicker.navigation.ImageGalleryItem
import dev.roxy.kryptonplayer.feature.videopicker.navigation.ImageGallerySessionStore
import dev.roxy.kryptonplayer.feature.videopicker.navigation.imageGalleryScreen
import dev.roxy.kryptonplayer.feature.videopicker.navigation.navigateToImageGallery
import dev.roxy.kryptonplayer.settings.navigation.navigateToSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

@EntryPoint
@InstallIn(SingletonComponent::class)
interface MediaNavGraphEntryPoint {
    fun localStorageMediaExporter(): LocalStorageMediaExporter
    fun telegramBotPayloadRouter(): TelegramBotPayloadRouter
    fun okHttpClient(): OkHttpClient
}

private val galleryDownloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

@Serializable
data object MediaRootRoute

fun NavGraphBuilder.mediaNavGraph(
    context: Context,
    navController: NavHostController,
) {
    navigation<MediaRootRoute>(
        startDestination = MediaPickerRoute()
    ) {
        mediaPickerScreen(
            onNavigateUp = navController::navigateUp,
            onPlayVideo = { uri ->
                val intent = Intent(context, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uri
                    val queryTitle = uri.safeQueryParameter("title")
                    if (!queryTitle.isNullOrBlank()) {
                        putExtra("title", queryTitle)
                    }
                }
                context.startActivity(intent)
            },
            onPlayVideos = { uris ->
                val intent = Intent(context, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uris.first()
                    putParcelableArrayListExtra(PlayerApi.API_PLAYLIST, ArrayList(uris))
                }
                context.startActivity(intent)
            },
            onFolderClick = navController::navigateToMediaPickerScreen,
            onSettingsClick = navController::navigateToSettings,
            onSearchClick = navController::navigateToSearch,
            onTelegramClick = navController::navigateToTelegramCloud,
            onReelsClick = { videos, startIndex, playlistKey ->
                val reelItems = videos.map { video ->
                    ReelItem(
                        uri = video.uriString,
                        title = video.nameWithExtension,
                        duration = video.duration,
                        thumbnailUri = video.artworkUri,
                        source = "local",
                        isImage = video.isImage
                    )
                }
                ReelsActivity.playlist = reelItems
                ReelsActivity.playlistKey = "local_$playlistKey"
                val intent = Intent(context, ReelsActivity::class.java).apply {
                    putExtra("reels_start_index", startIndex)
                    putExtra("reels_source", "local")
                }
                context.startActivity(intent)
            }
        )

        telegramCloudScreen(
            onNavigateUp = navController::navigateUp,
            onPlayVideo = { uri, title, roomId, token ->
                val intent = Intent(context, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uri
                    putExtra("title", title)
                    putExtra("is_telegram_cloud", true)
                    if (roomId != null && token != null) {
                        putExtra("watch_party_room_id", roomId)
                        putExtra("watch_party_token", token)
                    }
                }
                context.startActivity(intent)
            },
            onImageClick = { images, index ->

                val items = images.map { video ->
                    ImageGalleryItem(
                        url = video.uriString,
                        name = video.nameWithExtension,
                        externalId = video.externalId,
                        size = video.size
                    )
                }
                val routePayload = if (items.size <= 20) {
                    val itemsJson = Json.encodeToString(items)
                    if (itemsJson.length <= 24_576) {
                        android.util.Base64.encodeToString(itemsJson.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP)
                    } else {
                        ImageGallerySessionStore.put(items)
                    }
                } else {
                    ImageGallerySessionStore.put(items)
                }
                navController.navigateToImageGallery(routePayload, index)
            },
            onReelsClick = { videos, startIndex, playlistKey ->
                val reelItems = videos.map { video ->
                    val resolvedUri = if (video.uriString.isNotBlank()) video.uriString else video.path
                    val resolvedThumb = if (!video.artworkUri.isNullOrBlank()) video.artworkUri else video.path
                    val dbId = video.externalId ?: video.path.substringAfterLast("/").substringBefore("?")
                    ReelItem(
                        uri = resolvedUri,
                        title = video.nameWithExtension,
                        duration = video.duration,
                        thumbnailUri = resolvedThumb,
                        source = "cloud",
                        isImage = video.isImage,
                        dbId = dbId
                    )
                }
                ReelsActivity.playlist = reelItems
                ReelsActivity.playlistKey = "cloud_$playlistKey"
                val intent = Intent(context, ReelsActivity::class.java).apply {
                    putExtra("reels_start_index", startIndex)
                    putExtra("reels_source", "cloud")
                }
                context.startActivity(intent)
            }
        )

        imageGalleryScreen(
            onNavigateUp = navController::navigateUp,
            onDownload = { item ->
                val rawUrl = item.url.trim()
                if (rawUrl.isBlank()) return@imageGalleryScreen
                val lowerUrl = rawUrl.lowercase()
                val isPublicRemoteHttp = (lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://")) &&
                    !lowerUrl.contains("://127.0.0.1") &&
                    !lowerUrl.contains("://localhost")
                if (isPublicRemoteHttp) {
                    val downloadManager = context.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                    val request = android.app.DownloadManager.Request(android.net.Uri.parse(rawUrl))
                        .setTitle(item.name)
                        .setDescription("Downloading image from Telegram Cloud")
                        .setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                        .setDestinationInExternalPublicDir(android.os.Environment.DIRECTORY_PICTURES, "KryptonPlayer/${item.name}")
                        .setAllowedOverMetered(true)
                        .setAllowedOverRoaming(true)
                    try {
                        downloadManager.enqueue(request)
                        Toast.makeText(context, "Downloading ${item.name}", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(context, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                    return@imageGalleryScreen
                }

                Toast.makeText(context, "Saving ${item.name}...", Toast.LENGTH_SHORT).show()
                galleryDownloadScope.launch {
                    val entryPoint = EntryPointAccessors.fromApplication(
                        context.applicationContext,
                        MediaNavGraphEntryPoint::class.java,
                    )
                    val exporter = entryPoint.localStorageMediaExporter()
                    val router = entryPoint.telegramBotPayloadRouter()
                    val client = entryPoint.okHttpClient()
                    var tempFile: File? = null
                    val exportResult = runCatching {
                        val sourceFile: File? = when {
                            lowerUrl.startsWith("file://") || rawUrl.startsWith("/") -> {
                                val path = if (lowerUrl.startsWith("file://")) {
                                    android.net.Uri.parse(rawUrl).path
                                } else {
                                    rawUrl
                                }
                                path?.let(::File)?.takeIf { it.exists() && it.isFile }
                            }
                            lowerUrl.startsWith("torrent://") -> {
                                router.downloadTorrentMediaToPackCache(rawUrl) {}
                            }
                            else -> {
                                val fetchUrl = if (lowerUrl.startsWith("tdlib://")) {
                                    router.registerLoopbackProxyUri(android.net.Uri.parse(rawUrl))
                                } else {
                                    rawUrl
                                }
                                val tmp = File(context.cacheDir, "gallery_save_${System.currentTimeMillis()}_${item.name.replace(Regex("[^A-Za-z0-9._-]"), "_")}")
                                tempFile = tmp
                                client.newCall(Request.Builder().url(fetchUrl).get().build()).execute().use { resp ->
                                    if (!resp.isSuccessful) {
                                        throw IllegalStateException("HTTP ${resp.code}")
                                    }
                                    val body = resp.body ?: throw IllegalStateException("Empty body")
                                    body.byteStream().use { input ->
                                        FileOutputStream(tmp).use { output ->
                                            input.copyTo(output)
                                        }
                                    }
                                }
                                tmp.takeIf { it.exists() && it.length() > 0L }
                            }
                        }
                        if (sourceFile == null || !sourceFile.exists()) {
                            LocalExportResult.Error("Image is not available yet")
                        } else {
                            exporter.exportToDeviceStorage(
                                sourceFile = sourceFile,
                                fileName = item.name,
                                mimeType = SafeZipExtractor.mimeTypeFor(item.name),
                                category = "IMAGE",
                            )
                        }
                    }.getOrElse { err ->
                        LocalExportResult.Error(err.message ?: "Save failed")
                    }
                    tempFile?.delete()
                    withContext(Dispatchers.Main) {
                        val toastMsg = when (exportResult) {
                            is LocalExportResult.Success -> "Saved to ${exportResult.displayLocation}"
                            is LocalExportResult.NeedsPermission -> "Storage permission required to save to Pictures"
                            is LocalExportResult.Error -> exportResult.message
                        }
                        Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )

        searchScreen(
            onNavigateUp = navController::navigateUp,
            onPlayVideo = { uri ->
                val intent = Intent(context, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = uri
                }
                context.startActivity(intent)
            },
            onFolderClick = navController::navigateToMediaPickerScreen,
        )

    }
}
