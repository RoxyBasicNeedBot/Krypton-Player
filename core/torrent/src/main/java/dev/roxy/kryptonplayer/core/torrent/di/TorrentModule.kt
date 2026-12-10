package dev.roxy.kryptonplayer.core.torrent.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dev.roxy.kryptonplayer.core.torrent.TorrentSessionManager
import dev.roxy.kryptonplayer.core.torrent.TorrentStreamProvider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
interface TorrentModule {

    @Binds
    @Singleton
    fun bindTorrentStreamProvider(
        torrentSessionManager: TorrentSessionManager,
    ): TorrentStreamProvider
}
