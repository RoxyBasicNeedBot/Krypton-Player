package dev.roxy.kryptonplayer.core.data.repository

import android.util.Log
import dev.roxy.kryptonplayer.core.data.network.WatchPartyApi
import dev.roxy.kryptonplayer.core.data.network.models.CreateSyncRoomRequest
import dev.roxy.kryptonplayer.core.data.network.models.SyncRoomResponse
import kotlinx.coroutines.delay
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RemoteWatchPartyRepository @Inject constructor(
    private val watchPartyApi: WatchPartyApi,
) : WatchPartyRepository {

    companion object {
        private const val TAG = "WatchPartyRepo"
        private const val JOIN_RETRY_DELAY_MS = 350L
    }

    override suspend fun createSyncRoom(request: CreateSyncRoomRequest): Result<SyncRoomResponse> {
        return try {
            Result.success(watchPartyApi.createSyncRoom(request))
        } catch (e: HttpException) {
            val msg = when (e.code()) {
                401 -> "Watch Party authentication failed."
                413 -> "Room payload rejected (too large)."
                429 -> "Too many rooms created recently. Please wait and retry."
                else -> "Could not create Watch Party (HTTP ${e.code()})."
            }
            Log.w(TAG, "createSyncRoom HTTP ${e.code()}: ${e.message}")
            Result.failure(IllegalStateException(msg, e))
        } catch (e: Exception) {
            Log.w(TAG, "createSyncRoom failed: ${e.message}")
            Result.failure(IllegalStateException("Could not reach Watch Party server.", e))
        }
    }

    override suspend fun joinSyncRoom(roomId: String): Result<SyncRoomResponse> {
        var lastError: Exception? = null
        for (attempt in 0..1) {
            try {
                return Result.success(watchPartyApi.joinSyncRoom(roomId))
            } catch (e: HttpException) {
                val transient = e.code() == 502 || e.code() == 503 || e.code() == 504
                if (transient && attempt == 0) {
                    lastError = e
                    delay(JOIN_RETRY_DELAY_MS)
                    continue
                }
                val msg = when (e.code()) {
                    400 -> "Invalid room code format. Use ROXY-XXXX."
                    401 -> "Watch Party authentication failed."
                    404 -> "Watch Party room not found or expired."
                    409 -> "This Watch Party room is full (max 10 members)."
                    else -> "Could not join Watch Party (HTTP ${e.code()})."
                }
                Log.w(TAG, "joinSyncRoom HTTP ${e.code()}: ${e.message}")
                return Result.failure(IllegalStateException(msg, e))
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) {
                    delay(JOIN_RETRY_DELAY_MS)
                    continue
                }
                break
            } catch (e: Exception) {
                Log.w(TAG, "joinSyncRoom failed: ${e.message}")
                return Result.failure(IllegalStateException("Could not reach Watch Party server.", e))
            }
        }
        Log.w(TAG, "joinSyncRoom failed after retry: ${lastError?.message}")
        return Result.failure(IllegalStateException("Could not reach Watch Party server.", lastError))
    }
}
