package dev.roxy.kryptonplayer.core.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "extracted_packs")
data class ExtractedPackEntity(
    @PrimaryKey
    val packId: String,
    val sourceType: String,
    val sourceUri: String,
    val infoHash: String? = null,
    val title: String,
    val totalSize: Long = 0L,
    val status: String = STATUS_PENDING,
    val progress: Float = 0f,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
) {
    companion object {
        const val SOURCE_MAGNET = "MAGNET"
        const val SOURCE_TORRENT = "TORRENT"
        const val SOURCE_ZIP = "ZIP"

        const val STATUS_PENDING = "PENDING"
        const val STATUS_EXTRACTING = "EXTRACTING"
        const val STATUS_READY = "READY"
        const val STATUS_ERROR = "ERROR"
    }
}
