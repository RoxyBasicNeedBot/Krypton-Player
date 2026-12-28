package dev.roxy.kryptonplayer.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.roxy.kryptonplayer.core.database.dao.DirectoryDao
import dev.roxy.kryptonplayer.core.database.dao.MediumDao
import dev.roxy.kryptonplayer.core.database.dao.MediumStateDao
import dev.roxy.kryptonplayer.core.database.dao.DownloadDao
import dev.roxy.kryptonplayer.core.database.entities.AudioStreamInfoEntity
import dev.roxy.kryptonplayer.core.database.entities.DirectoryEntity
import dev.roxy.kryptonplayer.core.database.entities.MediumEntity
import dev.roxy.kryptonplayer.core.database.entities.MediumStateEntity
import dev.roxy.kryptonplayer.core.database.entities.SubtitleStreamInfoEntity
import dev.roxy.kryptonplayer.core.database.entities.VideoStreamInfoEntity
import dev.roxy.kryptonplayer.core.database.entities.DownloadEntity
import dev.roxy.kryptonplayer.core.database.entities.WatchLaterEntity
import dev.roxy.kryptonplayer.core.database.dao.WatchLaterDao

@Database(
    entities = [
        DirectoryEntity::class,
        MediumEntity::class,
        MediumStateEntity::class,
        VideoStreamInfoEntity::class,
        AudioStreamInfoEntity::class,
        SubtitleStreamInfoEntity::class,
        DownloadEntity::class,
        WatchLaterEntity::class,
        dev.roxy.kryptonplayer.core.database.entities.BookmarkEntity::class,
        dev.roxy.kryptonplayer.core.database.entities.NetworkStreamHistoryEntity::class,
        dev.roxy.kryptonplayer.core.database.entities.NetworkStreamConfigEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class MediaDatabase : RoomDatabase() {

    abstract fun mediumDao(): MediumDao

    abstract fun mediumStateDao(): MediumStateDao

    abstract fun directoryDao(): DirectoryDao

    abstract fun downloadDao(): DownloadDao

    abstract fun watchLaterDao(): WatchLaterDao

    abstract fun bookmarkDao(): dev.roxy.kryptonplayer.core.database.dao.BookmarkDao

    abstract fun networkStreamDao(): dev.roxy.kryptonplayer.core.database.dao.NetworkStreamDao

    companion object {
        const val DATABASE_NAME = "media_db"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Create the new media_state table
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_state` (
                        `uri` TEXT NOT NULL, 
                        `playback_position` INTEGER NOT NULL DEFAULT 0, 
                        `audio_track_index` INTEGER, 
                        `subtitle_track_index` INTEGER, 
                        `playback_speed` REAL, 
                        `last_played_time` INTEGER, 
                        `external_subs` TEXT NOT NULL DEFAULT '', 
                        `video_scale` REAL NOT NULL DEFAULT 1, 
                        PRIMARY KEY(`uri`)
                    )
                    """,
                )

                // Create index for the uri column
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_state_uri` ON `media_state` (`uri`)
                    """,
                )

                // Copy data from media table to media_state table
                db.execSQL(
                    """
                    INSERT INTO `media_state` (
                        `uri`, 
                        `playback_position`, 
                        `audio_track_index`, 
                        `subtitle_track_index`, 
                        `playback_speed`, 
                        `last_played_time`, 
                        `external_subs`, 
                        `video_scale`
                    ) 
                    SELECT 
                        `uri`, 
                        `playback_position`, 
                        `audio_track_index`, 
                        `subtitle_track_index`, 
                        `playback_speed`, 
                        `last_played_time`, 
                        `external_subs`, 
                        `video_scale` 
                    FROM `media`
                    """,
                )

                // Create a temporary table for the new media schema
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `media_new` (
                        `uri` TEXT NOT NULL, 
                        `path` TEXT NOT NULL, 
                        `filename` TEXT NOT NULL, 
                        `parent_path` TEXT NOT NULL, 
                        `last_modified` INTEGER NOT NULL, 
                        `size` INTEGER NOT NULL, 
                        `width` INTEGER NOT NULL, 
                        `height` INTEGER NOT NULL, 
                        `duration` INTEGER NOT NULL, 
                        `media_store_id` INTEGER NOT NULL, 
                        `format` TEXT, 
                        `thumbnail_path` TEXT, 
                        PRIMARY KEY(`uri`)
                    )
                    """,
                )

                // Copy data from the old media table to the new one
                db.execSQL(
                    """
                    INSERT INTO `media_new` (
                        `uri`, 
                        `path`, 
                        `filename`, 
                        `parent_path`, 
                        `last_modified`, 
                        `size`, 
                        `width`, 
                        `height`, 
                        `duration`, 
                        `media_store_id`, 
                        `format`, 
                        `thumbnail_path`
                    ) 
                    SELECT 
                        `uri`, 
                        `path`, 
                        `filename`, 
                        `parent_path`, 
                        `last_modified`, 
                        `size`, 
                        `width`, 
                        `height`, 
                        `duration`, 
                        `media_store_id`, 
                        `format`, 
                        `thumbnail_path` 
                    FROM `media`
                    """,
                )

                // Drop the old media table
                db.execSQL("DROP TABLE `media`")

                // Rename the new media table to media
                db.execSQL("ALTER TABLE `media_new` RENAME TO `media`")

                // Recreate the indices for the media table
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_uri` ON `media` (`uri`)
                    """,
                )
                db.execSQL(
                    """
                    CREATE UNIQUE INDEX IF NOT EXISTS `index_media_path` ON `media` (`path`)
                    """,
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Drop the unique index on path
                db.execSQL("DROP INDEX IF EXISTS `index_media_path`")

                // Recreate the index without unique constraint
                db.execSQL(
                    """
                    CREATE INDEX IF NOT EXISTS `index_media_path` ON `media` (`path`)
                    """,
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_state` ADD COLUMN `subtitle_delay` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `media_state` ADD COLUMN `subtitle_speed` REAL NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, 
                        `videoTitle` TEXT NOT NULL, 
                        `videoAuthor` TEXT NOT NULL, 
                        `videoUrl` TEXT NOT NULL, 
                        `thumbnailUrl` TEXT, 
                        `videoPath` TEXT NOT NULL, 
                        `extractor` TEXT NOT NULL, 
                        `fileSize` INTEGER NOT NULL, 
                        `duration` INTEGER NOT NULL, 
                        `downloadedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `watch_later_queue` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `fileId` TEXT NOT NULL,
                        `chatId` INTEGER NOT NULL,
                        `messageId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `fileSize` INTEGER NOT NULL,
                        `durationSeconds` INTEGER NOT NULL,
                        `streamUrl` TEXT NOT NULL,
                        `artworkUri` TEXT,
                        `status` TEXT NOT NULL,
                        `progress` REAL NOT NULL,
                        `addedAt` INTEGER NOT NULL,
                        `downloadedAt` INTEGER,
                        `localFilePath` TEXT
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `video_bookmarks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `mediaUri` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `formattedTime` TEXT NOT NULL,
                        `thumbnailPath` TEXT,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_state` ADD COLUMN `watch_duration_ms` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `media_state` SET `watch_duration_ms` = `playback_position` WHERE `playback_position` > 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `network_stream_history` (
                        `canonicalUrl` TEXT NOT NULL,
                        `url` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `hostLabel` TEXT NOT NULL,
                        `thumbnailUrl` TEXT,
                        `lastPlayedAtMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `lastPositionMs` INTEGER NOT NULL,
                        `formatHint` TEXT NOT NULL,
                        `isFavorite` INTEGER NOT NULL,
                        `qualityLabel` TEXT,
                        `savedHeadersJson` TEXT NOT NULL,
                        `savedSubtitlesJson` TEXT NOT NULL,
                        PRIMARY KEY(`canonicalUrl`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `network_stream_config` (
                        `id` INTEGER NOT NULL,
                        `customReferer` TEXT NOT NULL,
                        `customUserAgent` TEXT NOT NULL,
                        `customCookie` TEXT NOT NULL,
                        `customOrigin` TEXT NOT NULL,
                        `customAuth` TEXT NOT NULL,
                        `extraHeadersJson` TEXT NOT NULL,
                        `autoResolveHosters` INTEGER NOT NULL,
                        `hwAccelEnabled` INTEGER NOT NULL,
                        `downloadNotificationsEnabled` INTEGER NOT NULL,
                        `remoteAliasesUrl` TEXT NOT NULL,
                        `mirrorRaceEnabled` INTEGER NOT NULL,
                        `autoSniffOnFail` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
