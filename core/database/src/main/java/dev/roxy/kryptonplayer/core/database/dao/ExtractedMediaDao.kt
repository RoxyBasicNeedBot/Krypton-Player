package dev.roxy.kryptonplayer.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import dev.roxy.kryptonplayer.core.database.entities.ExtractedMediaEntity
import dev.roxy.kryptonplayer.core.database.entities.ExtractedPackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ExtractedMediaDao {

    @Query("SELECT * FROM extracted_packs ORDER BY updatedAt DESC, createdAt DESC")
    fun observeAllPacks(): Flow<List<ExtractedPackEntity>>

    @Query("SELECT * FROM extracted_media ORDER BY createdAt DESC, fileIndex ASC")
    fun observeAllMedia(): Flow<List<ExtractedMediaEntity>>

    @Query(
        """
        SELECT extracted_media.* FROM extracted_media
        INNER JOIN extracted_packs ON extracted_packs.packId = extracted_media.packId
        WHERE extracted_packs.status = 'READY'
        ORDER BY extracted_media.createdAt DESC, extracted_media.fileIndex ASC
        """,
    )
    fun observeReadyMedia(): Flow<List<ExtractedMediaEntity>>

    @Query("SELECT * FROM extracted_packs WHERE packId = :packId LIMIT 1")
    suspend fun getPack(packId: String): ExtractedPackEntity?

    @Query("SELECT * FROM extracted_media WHERE packId = :packId ORDER BY fileIndex ASC")
    suspend fun getMediaForPack(packId: String): List<ExtractedMediaEntity>

    @Upsert
    suspend fun upsertPack(pack: ExtractedPackEntity)

    @Upsert
    suspend fun upsertMediaItems(items: List<ExtractedMediaEntity>)

    @Query(
        """
        UPDATE extracted_packs
        SET status = :status, progress = :progress, errorMessage = :errorMessage, updatedAt = :updatedAt
        WHERE packId = :packId
        """,
    )
    suspend fun updatePackStatus(
        packId: String,
        status: String,
        progress: Float,
        errorMessage: String?,
        updatedAt: Long,
    )

    @Query("SELECT * FROM extracted_media WHERE mediaKey = :mediaKey LIMIT 1")
    suspend fun getMediaItem(mediaKey: String): ExtractedMediaEntity?

    @Query("DELETE FROM extracted_media WHERE mediaKey = :mediaKey")
    suspend fun deleteMediaItem(mediaKey: String)

    @Query("SELECT COUNT(*) FROM extracted_media WHERE packId = :packId AND category IN ('VIDEO', 'IMAGE')")
    suspend fun countPlayableMediaInPack(packId: String): Int

    @Query("DELETE FROM extracted_media WHERE packId = :packId")
    suspend fun deleteMediaForPack(packId: String)

    @Query("DELETE FROM extracted_packs WHERE packId = :packId")
    suspend fun deletePack(packId: String)

    @Transaction
    suspend fun deletePackAndMedia(packId: String) {
        deleteMediaForPack(packId)
        deletePack(packId)
    }
}
