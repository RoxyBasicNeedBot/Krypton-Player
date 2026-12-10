package dev.roxy.kryptonplayer.assistant

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.net.toUri
import dev.roxy.kryptonplayer.core.common.MainTargetTab
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.data.repository.MediaRepository
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.model.rankByVoiceQuery
import dev.roxy.kryptonplayer.feature.player.PlayerActivity
import dev.roxy.kryptonplayer.feature.player.ReelsActivity
import dev.roxy.kryptonplayer.feature.player.model.ReelItem
import dev.roxy.kryptonplayer.feature.player.utils.PlayerApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withContext
import java.io.File

enum class PlaybackVoiceAction {
    PLAY,
    PAUSE,
    NEXT,
    PREVIOUS,
}

sealed interface AssistantCommand {
    data class OpenTab(val tab: MainTargetTab, val query: String? = null) : AssistantCommand
    data object OpenTelegramCloud : AssistantCommand
    data object OpenSettings : AssistantCommand
    data object OpenReels : AssistantCommand
    data class PlayVideo(val query: String?) : AssistantCommand
    data class ControlPlayback(val action: PlaybackVoiceAction) : AssistantCommand
}

private const val ACTION_GMS_SEARCH = "com.google.android.gms.actions.SEARCH_ACTION"
private const val DEEP_LINK_SCHEME = "kryptonplayer"
private const val DEEP_LINK_HOST = "app"

/**
 * Parses Google Assistant, Gemini App Actions, voice search, and kryptonplayer://app deep-link intents.
 */
fun parseAssistantIntent(intent: Intent?): AssistantCommand? {
    intent ?: return null
    val action = intent.action
    val data = intent.data

    if (action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
        val query = extractQuery(data, intent, "q", "query", "media_name", SearchManager.QUERY, MediaStore.EXTRA_MEDIA_TITLE, Intent.EXTRA_TEXT)
        return AssistantCommand.PlayVideo(query)
    }

    if (action == Intent.ACTION_SEARCH || action == ACTION_GMS_SEARCH) {
        val query = extractQuery(data, intent, SearchManager.QUERY, "query", "q", Intent.EXTRA_TEXT)
        return AssistantCommand.OpenTab(MainTargetTab.SEARCH, query)
    }

    if (action == Intent.ACTION_VIEW && data != null && data.scheme == DEEP_LINK_SCHEME && data.host == DEEP_LINK_HOST) {
        val path = data.pathSegments.firstOrNull()?.lowercase().orEmpty()
        val query = extractQuery(data, intent, "q", "query", "media_name", SearchManager.QUERY)
        return when (path) {
            "search", "find" -> AssistantCommand.OpenTab(MainTargetTab.SEARCH, query)
            "play", "watch" -> AssistantCommand.PlayVideo(query)
            "feature", "open" -> {
                val feature = extractQuery(data, intent, "feature_name", "feature") ?: data.lastPathSegment
                mapFeatureToCommand(feature, query)
            }
            "home", "library", "videos", "folders" -> AssistantCommand.OpenTab(MainTargetTab.HOME)
            "explore", "discover", "movies", "shows" -> AssistantCommand.OpenTab(MainTargetTab.EXPLORE)
            "telegram", "cloud", "channels" -> AssistantCommand.OpenTelegramCloud
            "reels", "shorts" -> AssistantCommand.OpenReels
            "settings", "preferences" -> AssistantCommand.OpenSettings
            "pause", "stop" -> AssistantCommand.ControlPlayback(PlaybackVoiceAction.PAUSE)
            "resume", "continue" -> AssistantCommand.ControlPlayback(PlaybackVoiceAction.PLAY)
            "next", "skip" -> AssistantCommand.ControlPlayback(PlaybackVoiceAction.NEXT)
            "previous", "prev", "back" -> AssistantCommand.ControlPlayback(PlaybackVoiceAction.PREVIOUS)
            else -> {
                val feature = extractQuery(data, intent, "feature_name", "feature")
                if (feature != null) mapFeatureToCommand(feature, query) else AssistantCommand.OpenTab(MainTargetTab.HOME)
            }
        }
    }

    if (action == Intent.ACTION_VIEW) {
        val feature = extractQuery(data, intent, "feature_name", "feature")
        if (!feature.isNullOrBlank()) {
            val query = extractQuery(data, intent, "q", "query", SearchManager.QUERY)
            return mapFeatureToCommand(feature, query)
        }
    }

    return null
}

private fun mapFeatureToCommand(rawFeature: String?, query: String?): AssistantCommand {
    val normalized = rawFeature?.trim()?.lowercase().orEmpty()
    return when {
        normalized.contains("search") || normalized.contains("find") ->
            AssistantCommand.OpenTab(MainTargetTab.SEARCH, query)
        normalized.contains("explore") || normalized.contains("discover") || normalized.contains("movie") || normalized.contains("show") ->
            AssistantCommand.OpenTab(MainTargetTab.EXPLORE)
        normalized.contains("telegram") || normalized.contains("cloud") || normalized.contains("channel") || normalized.contains("watch") ->
            AssistantCommand.OpenTelegramCloud
        normalized.contains("reel") || normalized.contains("short") ->
            AssistantCommand.OpenReels
        normalized.contains("setting") || normalized.contains("pref") ->
            AssistantCommand.OpenSettings
        normalized.contains("pause") || normalized.contains("stop") ->
            AssistantCommand.ControlPlayback(PlaybackVoiceAction.PAUSE)
        normalized.contains("next") ->
            AssistantCommand.ControlPlayback(PlaybackVoiceAction.NEXT)
        normalized.contains("prev") ->
            AssistantCommand.ControlPlayback(PlaybackVoiceAction.PREVIOUS)
        normalized.contains("resume") || normalized.contains("play") ->
            AssistantCommand.PlayVideo(query)
        else -> AssistantCommand.OpenTab(MainTargetTab.HOME)
    }
}

private fun extractQuery(uri: Uri?, intent: Intent, vararg keys: String): String? {
    for (key in keys) {
        val fromUri = runCatching { uri?.getQueryParameter(key) }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fromUri != null) return fromUri.trim()
        val fromExtra = intent.getStringExtra(key)?.takeIf { it.isNotBlank() }
        if (fromExtra != null) return fromExtra.trim()
    }
    return null
}

/**
 * Resolves a voice play command against direct URIs, active playback, or the local video library.
 * Returns true if PlayerActivity was launched, false if fallback search UI should be shown instead.
 */
suspend fun executeVoicePlay(
    context: Context,
    query: String?,
    mediaRepository: MediaRepository,
    playbackController: PlaybackController,
): Boolean {
    val cleanQuery = query?.trim()
    if (!cleanQuery.isNullOrBlank() && isDirectPlayableUri(cleanQuery)) {
        withContext(Dispatchers.Main) {
            val playerIntent = Intent(context, PlayerActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                data = cleanQuery.toUri()
            }
            context.startActivity(playerIntent)
        }
        return true
    }

    if (cleanQuery.isNullOrBlank()) {
        val activeItem = playbackController.state.value.currentItem
        if (activeItem != null) {
            withContext(Dispatchers.Main) {
                playbackController.play()
                val playerIntent = Intent(context, PlayerActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    data = activeItem.uri
                    if (activeItem.title.isNotBlank()) putExtra("title", activeItem.title)
                }
                context.startActivity(playerIntent)
            }
            return true
        }
    }

    val videos = withContext(Dispatchers.IO) {
        mediaRepository.getVideosFlow().firstOrNull().orEmpty()
    }
    val matches = videos.rankByVoiceQuery(cleanQuery.orEmpty())
    if (matches.isEmpty()) {
        withContext(Dispatchers.Main) {
            val msg = if (cleanQuery.isNullOrBlank()) {
                "No local videos found to play"
            } else {
                "No direct match for \"$cleanQuery\" — showing search"
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
        return false
    }

    val playlistUris = ArrayList(matches.take(25).map { it.toPlayableUri() })
    val primary = matches.first()
    withContext(Dispatchers.Main) {
        val playerIntent = Intent(context, PlayerActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = playlistUris.first()
            putExtra("title", primary.displayName)
            putParcelableArrayListExtra(PlayerApi.API_PLAYLIST, playlistUris)
        }
        context.startActivity(playerIntent)
    }
    return true
}

suspend fun executeVoiceReels(
    context: Context,
    mediaRepository: MediaRepository,
) {
    val videos = withContext(Dispatchers.IO) {
        mediaRepository.getVideosFlow().firstOrNull().orEmpty()
            .filter { !it.isImage }
            .sortedWith(
                compareByDescending<Video> { it.lastPlayedAt?.time ?: 0L }
                    .thenByDescending { it.dateModified },
            )
            .take(100)
    }
    if (videos.isEmpty()) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, "No videos available for Reels", Toast.LENGTH_SHORT).show()
        }
        return
    }
    withContext(Dispatchers.Main) {
        ReelsActivity.playlist = videos.map { video ->
            ReelItem(
                uri = video.uriString.ifBlank { Uri.fromFile(File(video.path)).toString() },
                title = video.nameWithExtension,
                duration = video.duration,
                thumbnailUri = video.artworkUri,
                source = "local",
                isImage = video.isImage,
            )
        }
        ReelsActivity.playlistKey = "local_Assistant"
        val intent = Intent(context, ReelsActivity::class.java).apply {
            putExtra("reels_start_index", 0)
            putExtra("reels_source", "local")
        }
        context.startActivity(intent)
    }
}

fun executePlaybackVoiceControl(
    action: PlaybackVoiceAction,
    playbackController: PlaybackController,
) {
    when (action) {
        PlaybackVoiceAction.PLAY -> playbackController.play()
        PlaybackVoiceAction.PAUSE -> playbackController.pause()
        PlaybackVoiceAction.NEXT -> playbackController.seekToNext()
        PlaybackVoiceAction.PREVIOUS -> playbackController.seekToPrevious()
    }
}

private fun isDirectPlayableUri(value: String): Boolean {
    val lower = value.lowercase()
    return lower.startsWith("http://") ||
        lower.startsWith("https://") ||
        lower.startsWith("rtmp://") ||
        lower.startsWith("rtsp://") ||
        lower.startsWith("tdlib://")
}

private fun Video.toPlayableUri(): Uri =
    if (uriString.isNotBlank()) uriString.toUri() else Uri.fromFile(File(path))
