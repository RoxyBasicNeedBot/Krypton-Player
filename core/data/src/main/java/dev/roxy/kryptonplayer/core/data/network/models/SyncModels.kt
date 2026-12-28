package dev.roxy.kryptonplayer.core.data.network.models

import android.net.Uri
import com.google.gson.annotations.SerializedName

// Request body for creating a zero-cost Watch Party sync room (control metadata only — never video bytes)
data class CreateSyncRoomRequest(
    @SerializedName("file_id") val fileId: String,
    @SerializedName("video_name") val videoName: String? = null,
    @SerializedName("source_type") val sourceType: String = "tdlib",
    @SerializedName("stream_url") val streamUrl: String? = null,
    @SerializedName("chat_id") val chatId: Long? = null,
    @SerializedName("message_id") val messageId: Long? = null,
    @SerializedName("file_size") val fileSize: Long = 0L,
    @SerializedName("host_username") val hostUsername: String? = null,
    @SerializedName("host_client_id") val hostClientId: String? = null,
    @SerializedName("host_control_only") val hostControlOnly: Boolean = false,
)

// Response from create/join room endpoints
data class SyncRoomResponse(
    @SerializedName("room_id") val roomId: String,
    @SerializedName("file_id") val fileId: String,
    @SerializedName("host_username") val hostUsername: String,
    @SerializedName("stream_url") val streamUrl: String? = null,
    @SerializedName("video_name") val videoName: String? = null,
    @SerializedName("member_count") val memberCount: Int = 0,
    @SerializedName("source_type") val sourceType: String = "tdlib",
    @SerializedName("chat_id") val chatId: Long? = null,
    @SerializedName("message_id") val messageId: Long? = null,
    @SerializedName("file_size") val fileSize: Long = 0L,
    @SerializedName("host_control_only") val hostControlOnly: Boolean = false,
    @SerializedName("last_position_ms") val lastPositionMs: Long = 0L,
    @SerializedName("last_state") val lastState: String = "pause",
    @SerializedName("has_started") val hasStarted: Boolean = false,
    @SerializedName("expires_at") val expiresAt: Long = 0L,
) {
    /**
     * Resolves a zero-bandwidth-on-server playback URI for clients joining a room.
     * Prefers direct `tdlib://` MTProto streaming (or explicit direct HTTP URL) instead of proxying through the server.
     */
    fun toPlaybackUri(): String? {
        if (sourceType == "direct_url" && !streamUrl.isNullOrBlank()) {
            return streamUrl
        }
        if (sourceType == "local_match") {
            return null
        }
        if (fileId.isNotBlank() || (chatId != null && messageId != null)) {
            val builder = Uri.Builder()
                .scheme("tdlib")
                .authority("stream")
            if (fileId.isNotBlank()) builder.appendQueryParameter("fileId", fileId)
            if (chatId != null) builder.appendQueryParameter("chatId", chatId.toString())
            if (messageId != null) builder.appendQueryParameter("messageId", messageId.toString())
            if (!videoName.isNullOrBlank()) builder.appendQueryParameter("fileName", videoName)
            if (fileSize > 0L) builder.appendQueryParameter("size", fileSize.toString())
            return builder.build().toString()
        }
        return streamUrl?.takeIf { it.isNotBlank() }
    }
}

// Sealed class for sync events received via WebSocket
sealed class SyncEvent {
    data class RoomInfo(
        val roomId: String,
        val fileId: String,
        val hostUsername: String,
        val members: List<SyncMember>,
        val memberCount: Int,
        val hostControlOnly: Boolean = false,
        val sourceType: String = "tdlib",
        val lastPositionMs: Long = 0L,
        val lastState: String = "pause",
        val lastStateServerTime: Long = 0L,
        val serverTime: Long = 0L,
        val seq: Long = 0L,
        val videoName: String = "",
        val hasStarted: Boolean = false,
    ) : SyncEvent()

    data class Play(
        val positionMs: Long,
        val fromUser: String,
        val serverTime: Long = 0L,
        val clientSentAt: Long = 0L,
        val seq: Long = 0L,
    ) : SyncEvent()

    data class Pause(
        val positionMs: Long,
        val fromUser: String,
        val serverTime: Long = 0L,
        val clientSentAt: Long = 0L,
        val seq: Long = 0L,
    ) : SyncEvent()

    data class Seek(
        val positionMs: Long,
        val fromUser: String,
        val serverTime: Long = 0L,
        val clientSentAt: Long = 0L,
        val seq: Long = 0L,
    ) : SyncEvent()

    data class SyncPosition(
        val positionMs: Long,
        val isPlaying: Boolean,
        val fromUser: String,
        val serverTime: Long = 0L,
        val clientSentAt: Long = 0L,
        val seq: Long = 0L,
    ) : SyncEvent()

    data class PongClock(
        val clientSentAt: Long,
        val serverTime: Long,
    ) : SyncEvent()

    data class UserJoined(
        val username: String,
        val memberCount: Int,
        val members: List<SyncMember> = emptyList(),
    ) : SyncEvent()

    data class UserLeft(
        val username: String,
        val memberCount: Int,
        val members: List<SyncMember> = emptyList(),
    ) : SyncEvent()

    data class Chat(
        val message: String,
        val fromUser: String,
        val timestamp: String,
        val fromUserId: Int = 0,
        val isHost: Boolean = false,
        val serverTime: Long = 0L,
    ) : SyncEvent()

    data class Error(val message: String) : SyncEvent()
    data object RoomClosed : SyncEvent()
    data object Disconnected : SyncEvent()
}

data class SyncMember(
    @SerializedName("user_id") val userId: Int,
    val username: String,
    @SerializedName("is_host") val isHost: Boolean = false,
)

// Chat message to send
data class ChatMessage(
    val type: String = "chat",
    val message: String,
)
