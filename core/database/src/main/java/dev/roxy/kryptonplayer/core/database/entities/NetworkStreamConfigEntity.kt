package dev.roxy.kryptonplayer.core.database.entities

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "network_stream_config")
data class NetworkStreamConfigEntity(
    @PrimaryKey val id: Int = 1,
    val customReferer: String = "",
    val customUserAgent: String = "",
    val customCookie: String = "",
    val customOrigin: String = "",
    val customAuth: String = "",
    val extraHeadersJson: String = "{}",
    val autoResolveHosters: Boolean = true,
    val hwAccelEnabled: Boolean = true,
    val downloadNotificationsEnabled: Boolean = true,
    val remoteAliasesUrl: String = "",
    val mirrorRaceEnabled: Boolean = true,
    val autoSniffOnFail: Boolean = true,
)
