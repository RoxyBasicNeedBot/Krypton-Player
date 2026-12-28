package dev.roxy.kryptonplayer.core.data.repository

import dev.roxy.kryptonplayer.core.data.network.models.CreateSyncRoomRequest
import dev.roxy.kryptonplayer.core.data.network.models.SyncRoomResponse

interface WatchPartyRepository {
    suspend fun createSyncRoom(request: CreateSyncRoomRequest): Result<SyncRoomResponse>
    suspend fun joinSyncRoom(roomId: String): Result<SyncRoomResponse>
}
