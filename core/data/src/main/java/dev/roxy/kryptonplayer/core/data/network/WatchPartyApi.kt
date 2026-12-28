package dev.roxy.kryptonplayer.core.data.network

import dev.roxy.kryptonplayer.core.data.network.models.CreateSyncRoomRequest
import dev.roxy.kryptonplayer.core.data.network.models.SyncRoomResponse
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * Dedicated Retrofit API pointing at [NetworkConfig.WATCH_PARTY_BASE_URL]
 * (Cloudflare Workers + SQLite Durable Objects free-tier sync gateway).
 */
interface WatchPartyApi {
    @POST("api/sync/create")
    suspend fun createSyncRoom(
        @Body body: CreateSyncRoomRequest,
    ): SyncRoomResponse

    @GET("api/sync/join/{roomId}")
    suspend fun joinSyncRoom(
        @Path("roomId") roomId: String,
    ): SyncRoomResponse
}
