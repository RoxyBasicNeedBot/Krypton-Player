package dev.roxy.kryptonplayer.core.data.network.extractor

import android.content.Context
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.roxy.kryptonplayer.core.database.dao.NetworkStreamDao
import dev.roxy.kryptonplayer.core.database.entities.NetworkStreamConfigEntity
import dev.roxy.kryptonplayer.core.database.entities.NetworkStreamHistoryEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map

data class NetworkStreamDbHistoryRecord(
    val canonicalUrl: String,
    val url: String,
    val title: String,
    val hostLabel: String,
    val thumbnailUrl: String? = null,
    val lastPlayedAtMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val formatHint: String = "STREAM",
    val isFavorite: Boolean = false,
    val qualityLabel: String? = null,
    val savedHeadersJson: String = "{}",
    val savedSubtitlesJson: String = "[]",
)

data class NetworkStreamDbConfigRecord(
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

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NetworkStreamDbEntryPoint {
    fun networkStreamDao(): NetworkStreamDao
}

/**
 * Exposes Room-backed Network Stream history & engine configuration to non-Hilt UI modules (`core:ui`)
 * using the app's existing singleton `MediaDatabase` instance (never creating a duplicate database).
 */
object NetworkStreamRoomBridge {

    private fun daoOrNull(context: Context): NetworkStreamDao? = runCatching {
        EntryPointAccessors.fromApplication(
            context.applicationContext,
            NetworkStreamDbEntryPoint::class.java,
        ).networkStreamDao()
    }.getOrNull()

    fun isAvailable(context: Context): Boolean = daoOrNull(context) != null

    fun observeHistory(context: Context): Flow<List<NetworkStreamDbHistoryRecord>> {
        val dao = daoOrNull(context) ?: return emptyFlow()
        return dao.observeHistory().map { list -> list.map { it.toRecord() } }
    }

    suspend fun getAllHistory(context: Context): List<NetworkStreamDbHistoryRecord>? {
        val dao = daoOrNull(context) ?: return null
        return runCatching { dao.getAllHistory().map { it.toRecord() } }.getOrNull()
    }

    suspend fun upsertHistory(context: Context, record: NetworkStreamDbHistoryRecord): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.upsertHistory(record.toEntity()) }.isSuccess
    }

    suspend fun upsertAllHistory(context: Context, records: List<NetworkStreamDbHistoryRecord>): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.upsertAllHistory(records.map { it.toEntity() }) }.isSuccess
    }

    suspend fun updateFavorite(context: Context, canonicalUrl: String, isFavorite: Boolean): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.updateFavorite(canonicalUrl, isFavorite) }.isSuccess
    }

    suspend fun updatePlaybackPosition(
        context: Context,
        canonicalUrl: String,
        positionMs: Long,
        durationMs: Long,
        playedAtMs: Long,
    ): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.updatePlaybackPosition(canonicalUrl, positionMs, durationMs, playedAtMs) }.isSuccess
    }

    suspend fun deleteHistory(context: Context, canonicalUrl: String): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.deleteHistory(canonicalUrl) }.isSuccess
    }

    suspend fun clearHistory(context: Context): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.clearHistory() }.isSuccess
    }

    fun observeConfig(context: Context): Flow<NetworkStreamDbConfigRecord?> {
        val dao = daoOrNull(context) ?: return emptyFlow()
        return dao.observeConfig().map { it?.toRecord() }
    }

    suspend fun getConfig(context: Context): NetworkStreamDbConfigRecord? {
        val dao = daoOrNull(context) ?: return null
        return runCatching { dao.getConfig()?.toRecord() }.getOrNull()
    }

    suspend fun upsertConfig(context: Context, record: NetworkStreamDbConfigRecord): Boolean {
        val dao = daoOrNull(context) ?: return false
        return runCatching { dao.upsertConfig(record.toEntity()) }.isSuccess
    }

    private fun NetworkStreamHistoryEntity.toRecord() = NetworkStreamDbHistoryRecord(
        canonicalUrl = canonicalUrl,
        url = url,
        title = title,
        hostLabel = hostLabel,
        thumbnailUrl = thumbnailUrl,
        lastPlayedAtMs = lastPlayedAtMs,
        durationMs = durationMs,
        lastPositionMs = lastPositionMs,
        formatHint = formatHint,
        isFavorite = isFavorite,
        qualityLabel = qualityLabel,
        savedHeadersJson = savedHeadersJson,
        savedSubtitlesJson = savedSubtitlesJson,
    )

    private fun NetworkStreamDbHistoryRecord.toEntity() = NetworkStreamHistoryEntity(
        canonicalUrl = canonicalUrl,
        url = url,
        title = title,
        hostLabel = hostLabel,
        thumbnailUrl = thumbnailUrl,
        lastPlayedAtMs = lastPlayedAtMs,
        durationMs = durationMs,
        lastPositionMs = lastPositionMs,
        formatHint = formatHint,
        isFavorite = isFavorite,
        qualityLabel = qualityLabel,
        savedHeadersJson = savedHeadersJson,
        savedSubtitlesJson = savedSubtitlesJson,
    )

    private fun NetworkStreamConfigEntity.toRecord() = NetworkStreamDbConfigRecord(
        customReferer = customReferer,
        customUserAgent = customUserAgent,
        customCookie = customCookie,
        customOrigin = customOrigin,
        customAuth = customAuth,
        extraHeadersJson = extraHeadersJson,
        autoResolveHosters = autoResolveHosters,
        hwAccelEnabled = hwAccelEnabled,
        downloadNotificationsEnabled = downloadNotificationsEnabled,
        remoteAliasesUrl = remoteAliasesUrl,
        mirrorRaceEnabled = mirrorRaceEnabled,
        autoSniffOnFail = autoSniffOnFail,
    )

    private fun NetworkStreamDbConfigRecord.toEntity() = NetworkStreamConfigEntity(
        id = 1,
        customReferer = customReferer,
        customUserAgent = customUserAgent,
        customCookie = customCookie,
        customOrigin = customOrigin,
        customAuth = customAuth,
        extraHeadersJson = extraHeadersJson,
        autoResolveHosters = autoResolveHosters,
        hwAccelEnabled = hwAccelEnabled,
        downloadNotificationsEnabled = downloadNotificationsEnabled,
        remoteAliasesUrl = remoteAliasesUrl,
        mirrorRaceEnabled = mirrorRaceEnabled,
        autoSniffOnFail = autoSniffOnFail,
    )
}
