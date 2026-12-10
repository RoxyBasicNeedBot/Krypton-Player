package dev.roxy.kryptonplayer.core.database.entities

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "extracted_media",
    indices = [
        Index(value = ["packId"]),
    ],
)
data class ExtractedMediaEntity(
    @PrimaryKey
    val mediaKey: String,
    val packId: String,
    val fileIndex: Int,
    val fileName: String,
    val relativePath: String,
    val localPath: String? = null,
    val streamUri: String,
    val size: Long = 0L,
    val category: String = CATEGORY_OTHER,
    val mimeType: String = "application/octet-stream",
    val isDownloaded: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    companion object {
        const val CATEGORY_VIDEO = "VIDEO"
        const val CATEGORY_IMAGE = "IMAGE"
        const val CATEGORY_SUBTITLE = "SUBTITLE"
        const val CATEGORY_ARCHIVE = "ARCHIVE"
        const val CATEGORY_OTHER = "OTHER"

        fun createMediaKey(packId: String, fileIndex: Int): String = "$packId:$fileIndex"
    }
}
