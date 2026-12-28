package dev.roxy.kryptonplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import dev.roxy.kryptonplayer.core.database.entities.NetworkStreamConfigEntity
import dev.roxy.kryptonplayer.core.database.entities.NetworkStreamHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface NetworkStreamDao {

    @Query("SELECT * FROM network_stream_history ORDER BY lastPlayedAtMs DESC")
    fun observeHistory(): Flow<List<NetworkStreamHistoryEntity>>

    @Query("SELECT * FROM network_stream_history ORDER BY lastPlayedAtMs DESC")
    suspend fun getAllHistory(): List<NetworkStreamHistoryEntity>

    @Query("SELECT * FROM network_stream_history WHERE canonicalUrl = :canonicalUrl LIMIT 1")
    suspend fun getHistoryByKey(canonicalUrl: String): NetworkStreamHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: NetworkStreamHistoryEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllHistory(entries: List<NetworkStreamHistoryEntity>)

    @Query("UPDATE network_stream_history SET isFavorite = :isFavorite WHERE canonicalUrl = :canonicalUrl")
    suspend fun updateFavorite(canonicalUrl: String, isFavorite: Boolean)

    @Query("UPDATE network_stream_history SET lastPositionMs = :positionMs, durationMs = :durationMs, lastPlayedAtMs = :playedAtMs WHERE canonicalUrl = :canonicalUrl")
    suspend fun updatePlaybackPosition(canonicalUrl: String, positionMs: Long, durationMs: Long, playedAtMs: Long)

    @Query("DELETE FROM network_stream_history WHERE canonicalUrl = :canonicalUrl")
    suspend fun deleteHistory(canonicalUrl: String)

    @Query("DELETE FROM network_stream_history")
    suspend fun clearHistory()

    @Query("SELECT * FROM network_stream_config WHERE id = 1 LIMIT 1")
    fun observeConfig(): Flow<NetworkStreamConfigEntity?>

    @Query("SELECT * FROM network_stream_config WHERE id = 1 LIMIT 1")
    suspend fun getConfig(): NetworkStreamConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConfig(config: NetworkStreamConfigEntity)
}
