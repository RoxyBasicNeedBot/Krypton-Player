package dev.roxy.kryptonplayer.core.data.repository

import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import dev.roxy.kryptonplayer.core.data.network.TelegramApi
import dev.roxy.kryptonplayer.core.data.network.TelegramAuthResponse
import dev.roxy.kryptonplayer.core.data.network.TelegramUserProfileResponse
import dev.roxy.kryptonplayer.core.data.network.models.TelegramVideoDto
import dev.roxy.kryptonplayer.core.data.telegram.TelegramBotPayloadRouter
import dev.roxy.kryptonplayer.core.database.dao.ExtractedMediaDao
import dev.roxy.kryptonplayer.core.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TelegramRepository @Inject constructor(
    private val telegramApi: TelegramApi,
    private val telegramCacheManager: dev.roxy.kryptonplayer.core.data.cache.TelegramCacheManager,
    private val telegramBotPayloadRouter: TelegramBotPayloadRouter,
    private val extractedMediaDao: ExtractedMediaDao,
) {
    companion object {
        private const val DELETE_TOMBSTONE_TTL_MS = 120_000L
    }

    private val recentlyDeletedKeys = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun pruneDeletedKeys(now: Long) {
        val iterator = recentlyDeletedKeys.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (now - entry.value > DELETE_TOMBSTONE_TTL_MS) {
                iterator.remove()
            }
        }
    }

    private fun extractFileIdFromUri(uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            android.net.Uri.parse(uriString).getQueryParameter("fileId")
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun isDtoDeleted(dto: TelegramVideoDto, now: Long): Boolean {
        pruneDeletedKeys(now)
        val keys = listOfNotNull(dto.id, dto.fileId).map { it.trim() }.filter { it.isNotEmpty() }
        return keys.any { recentlyDeletedKeys.containsKey(it) }
    }

    private fun isVideoDeleted(video: Video, now: Long): Boolean {
        pruneDeletedKeys(now)
        val keys = listOfNotNull(video.externalId, extractFileIdFromUri(video.uriString))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return keys.any { recentlyDeletedKeys.containsKey(it) }
    }

    fun markDirectDeleted(keys: Collection<String>, token: String) {
        val now = System.currentTimeMillis()
        val normalized = keys.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (normalized.isEmpty()) return
        normalized.forEach { recentlyDeletedKeys[it] = now }
        if (token.isNotBlank()) {
            val cached = telegramCacheManager.getCloudVideos(token)
            if (cached.isNotEmpty()) {
                val filtered = cached.filterNot { video ->
                    val ext = video.externalId?.trim()
                    val uriFileId = extractFileIdFromUri(video.uriString)
                    (ext != null && ext in normalized) ||
                        (uriFileId != null && uriFileId in normalized) ||
                        video.id.toString() in normalized
                }
                telegramCacheManager.saveCloudVideos(filtered, token)
            }
        }
    }

    fun getTelegramVideosFlow(token: String): Flow<List<Video>> = channelFlow {
        val directState = MutableStateFlow(
            telegramCacheManager.getCloudVideos(token)
                .filterNot { isVideoDeleted(it, System.currentTimeMillis()) }
        )

        val remoteJob = launch(Dispatchers.IO) {
            try {
                val response = telegramApi.getVideos(token)
                val edgeItems = runCatching { telegramApi.getEdgeItems(token).items }
                    .getOrDefault(emptyList())

                val personalCloudDtos = response.videos.filter { dto ->
                    val isChannelVideo = (dto.channelId != null && dto.channelId != 0L) ||
                        (dto.chatId != null && dto.chatId < 0 && dto.chatId != dto.userId)
                    !isChannelVideo
                }
                val now = System.currentTimeMillis()
                val combinedDtos = buildList {
                    addAll(personalCloudDtos)
                    edgeItems.forEach { add(it.toTelegramVideoDto()) }
                }.filterNot { isDtoDeleted(it, now) }

                val directDtos = telegramBotPayloadRouter.routePayloadsAsync(combinedDtos, token)
                val videos = mapDirectDtosToVideos(directDtos, token)
                    .filterNot { isVideoDeleted(it, System.currentTimeMillis()) }
                telegramCacheManager.saveCloudVideos(videos, token)
                directState.value = videos
            } catch (e: Exception) {
                recordRepoError("getTelegramVideosFlow", e)
            }
        }

        combine(
            directState,
            extractedMediaDao.observeAllPacks(),
            extractedMediaDao.observeReadyMedia(),
        ) { directVideos, packs, extractedMedia ->
            val extractedVideos = telegramBotPayloadRouter.mapExtractedEntitiesToVideos(packs, extractedMedia)
            (extractedVideos + directVideos).distinctBy { "${it.id}_${it.uriString}" }
        }.collect { merged ->
            send(merged)
        }
        remoteJob.join()
    }

    private fun mapDirectDtosToVideos(
        dtos: List<TelegramVideoDto>,
        token: String,
    ): List<Video> = dtos.mapNotNull { dto ->
        if (dto.fileId == null) return@mapNotNull null

        // Ensure channel-originating videos do not leak into personal cloud
        val isChannelVideo = (dto.channelId != null && dto.channelId != 0L) ||
            (dto.chatId != null && dto.chatId < 0 && dto.chatId != dto.userId)
        if (isChannelVideo) return@mapNotNull null

        val fallbackUrl = NetworkConfig.streamUrl(dto.fileId, token)
        val mimeType = dto.mimeType ?: ""
        val fileName = dto.fileName ?: "Unknown"
        val fileSize = dto.fileSize ?: 0L

        val isImage = mimeType.startsWith("image/", ignoreCase = true) ||
            listOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".tiff", ".svg", ".heic", ".heif")
                .any { fileName.endsWith(it, ignoreCase = true) }

        val chatId = dto.chatId ?: dto.channelId ?: dto.userId
        val messageId = dto.messageId
        val encodedFallback = java.net.URLEncoder.encode(fallbackUrl, "UTF-8")
        val safeName = try { java.net.URLEncoder.encode(fileName, "UTF-8") } catch (_: Exception) { "video.mp4" }
        val effectiveThumbId = dto.thumbFileId?.takeIf { it.isNotBlank() } ?: dto.thumbUrl?.takeIf { it.isNotBlank() }
        val thumbParam = if (!effectiveThumbId.isNullOrEmpty() && !effectiveThumbId.startsWith("http") && !effectiveThumbId.startsWith("data:image")) {
            "&thumbFileId=${java.net.URLEncoder.encode(effectiveThumbId, "UTF-8")}"
        } else ""
        val channelUser = if (chatId != null) telegramCacheManager.getChannelUsername(chatId, token) else null
        val userParam = if (!channelUser.isNullOrEmpty()) "&username=${java.net.URLEncoder.encode(channelUser, "UTF-8")}" else ""
        val streamUrl = if (chatId != null && messageId != null) {
            "tdlib://stream?chatId=$chatId&messageId=$messageId&fileId=${dto.fileId}&size=$fileSize&name=$safeName$thumbParam$userParam&fallback=$encodedFallback"
        } else {
            "tdlib://stream?fileId=${dto.fileId}&size=$fileSize&name=$safeName$thumbParam$userParam&fallback=$encodedFallback"
        }

        val durationMs = if (isImage) 0L else ((dto.duration ?: 0.0).toLong()) * 1000L
        val formattedDuration = if (isImage) "" else formatDuration(durationMs)

        val resolvedArtworkUri = when {
            effectiveThumbId != null && (effectiveThumbId.startsWith("data:image") || effectiveThumbId.startsWith("http")) -> effectiveThumbId
            !effectiveThumbId.isNullOrEmpty() -> NetworkConfig.thumbnailUrl(effectiveThumbId)
            isImage -> fallbackUrl
            else -> null
        }

        Video(
            id = dto.fileId.hashCode().toLong(),
            path = fallbackUrl,
            parentPath = "Telegram Cloud",
            duration = durationMs,
            uriString = streamUrl,
            nameWithExtension = fileName,
            width = 0,
            height = 0,
            size = fileSize,
            formattedDuration = formattedDuration,
            formattedFileSize = formatFileSize(fileSize),
            artworkUri = resolvedArtworkUri,
            externalId = dto.fileId ?: dto.id,
            isImage = isImage
        )
    }

    suspend fun deleteVideo(
        dbId: String,
        token: String,
        extraKeys: Collection<String> = emptyList(),
    ): Boolean {
        val cleanId = dbId.trim()
        if (cleanId.isEmpty()) return false
        markDirectDeleted(listOf(cleanId) + extraKeys, token)
        return try {
            telegramApi.deleteVideo(cleanId, token)
            true
        } catch (e: retrofit2.HttpException) {
            if (e.code() == 404) {
                true
            } else {
                recordRepoError("deleteVideo($cleanId)", e)
                false
            }
        } catch (e: Exception) {
            recordRepoError("deleteVideo($cleanId)", e)
            false
        }
    }

    suspend fun verifyToken(token: String): TelegramAuthResponse? {
        return try {
            telegramApi.verifyToken(token)
        } catch (e: Throwable) {
            recordRepoError("verifyToken", e)
            null
        }
    }

    suspend fun getUserProfile(token: String): TelegramUserProfileResponse? {
        return try {
            telegramApi.getUserProfile(token)
        } catch (e: Throwable) {
            recordRepoError("getUserProfile", e)
            null
        }
    }

    suspend fun createShareLink(token: String, fileId: String, durationHours: Int): String? {
        return try {
            val response = telegramApi.createShareLink(token, dev.roxy.kryptonplayer.core.data.network.CreateShareRequest(fileId, durationHours))
            response.shareUrl
        } catch (e: Exception) {
            recordRepoError("createShareLink", e)
            null
        }
    }

    suspend fun addChannel(username: String, token: String): dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse? {
        return try {
            telegramApi.addChannel(token, dev.roxy.kryptonplayer.core.data.network.models.AddChannelRequest(username))
        } catch (e: Exception) {
            recordRepoError("addChannel", e)
            null
        }
    }

    suspend fun getChannels(token: String): List<dev.roxy.kryptonplayer.core.data.network.models.ChannelResponse> {
        return try {
            val channels = telegramApi.getChannels(token).channels
            if (channels.isNotEmpty()) {
                telegramCacheManager.saveChannels(channels, token)
            }
            channels
        } catch (e: Exception) {
            recordRepoError("getChannels", e)
            telegramCacheManager.getChannels(token)
        }
    }

    suspend fun removeChannel(channelId: Long, token: String): Boolean {
        return try {
            telegramApi.removeChannel(channelId, token)
            true
        } catch (e: Exception) {
            recordRepoError("removeChannel($channelId)", e)
            false
        }
    }

    suspend fun getChannelVideos(channelId: Long, token: String, skip: Int = 0, limit: Int = 50, query: String? = null): List<Video> {
        return try {
            val response = telegramApi.getChannelVideos(channelId, token, skip, limit, query)
            response.videos.mapNotNull { dto ->
                if (dto.fileId == null) return@mapNotNull null
                
                val fallbackUrl = NetworkConfig.streamUrl(dto.fileId, token)
                val mimeType = dto.mimeType ?: ""
                val fileName = dto.fileName ?: "Unknown"
                val fileSize = dto.fileSize ?: 0L

                val isImage = mimeType.startsWith("image/", ignoreCase = true) ||
                    listOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".bmp", ".tiff", ".svg", ".heic", ".heif")
                        .any { fileName.endsWith(it, ignoreCase = true) }

                val chatId = dto.chatId ?: dto.channelId ?: channelId
                val messageId = dto.messageId
                val encodedFallback = java.net.URLEncoder.encode(fallbackUrl, "UTF-8")
                val safeName = try { java.net.URLEncoder.encode(fileName, "UTF-8") } catch (_: Exception) { "video.mp4" }
                val channelUser = telegramCacheManager.getChannelUsername(chatId, token)
                val userParam = if (!channelUser.isNullOrEmpty()) "&username=${java.net.URLEncoder.encode(channelUser, "UTF-8")}" else ""
                val streamUrl = if (messageId != null && !isImage) {
                    "tdlib://stream?chatId=$chatId&messageId=$messageId&fileId=${dto.fileId}&size=$fileSize&name=$safeName$userParam&fallback=$encodedFallback"
                } else {
                    "tdlib://stream?fileId=${dto.fileId}&size=$fileSize&name=$safeName$userParam&fallback=$encodedFallback"
                }
                
                val durationMs = if (isImage) 0L else ((dto.duration ?: 0.0).toLong()) * 1000L
                val formattedDuration = if (isImage) "" else formatDuration(durationMs)

                // Map to domain Video model
                Video(
                    id = dto.fileId.hashCode().toLong(),
                    path = fallbackUrl,
                    parentPath = "Channel Videos",
                    duration = durationMs,
                    uriString = streamUrl,
                    nameWithExtension = fileName,
                    width = 0,
                    height = 0,
                    size = fileSize,
                    formattedDuration = formattedDuration,
                    formattedFileSize = formatFileSize(fileSize),
                    artworkUri = dto.thumbUrl?.let { 
                        if (it.startsWith("data:image")) it else NetworkConfig.thumbnailUrl(it)
                    } ?: if (isImage) fallbackUrl else null,
                    externalId = dto.fileId ?: dto.id,
                    isImage = isImage
                )
            }
        } catch (e: Exception) {
            recordRepoError("getChannelVideos($channelId)", e)
            emptyList()
        }
    }

    suspend fun getChannelPosts(
        channelId: Long,
        token: String,
        skip: Int = 0,
        limit: Int = 30,
        searchQuery: String? = null,
        postType: String? = null
    ): List<dev.roxy.kryptonplayer.core.data.network.models.ChannelPostDto> {
        return try {
            val response = telegramApi.getChannelPosts(channelId, token, skip, limit, searchQuery, postType)
            val posts = response.posts.map { post ->
                if (post.channelId == 0L) post.copy(channelId = channelId) else post
            }
            if (skip == 0 && searchQuery.isNullOrEmpty() && postType == null && posts.isNotEmpty()) {
                telegramCacheManager.saveChannelPosts(channelId, posts, token)
            }
            posts
        } catch (e: Exception) {
            recordRepoError("getChannelPosts($channelId)", e)
            if (skip == 0 && searchQuery.isNullOrEmpty() && postType == null) {
                telegramCacheManager.getChannelPosts(channelId, token).map { post ->
                    if (post.channelId == 0L) post.copy(channelId = channelId) else post
                }
            } else {
                emptyList()
            }
        }
    }

    suspend fun getChannelStats(
        channelId: Long,
        token: String
    ): dev.roxy.kryptonplayer.core.data.network.models.ChannelStatsResponse? {
        return try {
            val stats = telegramApi.getChannelStats(channelId, token)
            telegramCacheManager.saveChannelStats(channelId, stats, token)
            stats
        } catch (e: Exception) {
            recordRepoError("getChannelStats($channelId)", e)
            telegramCacheManager.getChannelStats(channelId, token)
        }
    }

    fun clearCache() {
        telegramCacheManager.clearAll()
    }

    suspend fun refreshChannel(
        channelId: Long,
        token: String
    ): Boolean {
        return try {
            telegramApi.refreshChannel(channelId, token)
            true
        } catch (e: Exception) {
            recordRepoError("refreshChannel($channelId)", e)
            false
        }
    }

    private fun recordRepoError(operation: String, error: Throwable) {
        if (error is kotlinx.coroutines.CancellationException) return
        dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub.recordError(
            "TelegramRepo",
            "$operation failed",
            error,
            category = "API_ERROR",
        )
        error.printStackTrace()
    }

    private fun formatFileSize(size: Long): String {
        if (size <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(size.toDouble()) / Math.log10(1024.0)).toInt()
        return String.format("%.1f %s", size / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
    }

    private fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0) return ""
        val totalSeconds = durationMs / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format("%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format("%02d:%02d", minutes, seconds)
        }
    }
}
