package dev.roxy.kryptonplayer.core.torrent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.roxy.kryptonplayer.core.common.Logger
import dev.roxy.kryptonplayer.core.torrent.TorrentProgressSnapshot
import dev.roxy.kryptonplayer.core.torrent.TorrentSessionManager
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service keeping background torrent pack extraction alive with progress notification,
 * partial wake lock, and Wi-Fi lock.
 */
@AndroidEntryPoint
class TorrentExtractService : Service() {

    companion object {
        private const val TAG = "TorrentExtractService"
        const val CHANNEL_ID = "krypton_torrent_extract"
        const val NOTIFICATION_ID = 10002

        const val ACTION_START = "dev.roxy.kryptonplayer.action.START_TORRENT_EXTRACT"
        const val ACTION_CANCEL = "dev.roxy.kryptonplayer.action.CANCEL_TORRENT_EXTRACT"
        const val ACTION_CANCEL_ALL = "dev.roxy.kryptonplayer.action.CANCEL_ALL_TORRENT_EXTRACT"
        const val ACTION_STOP = "dev.roxy.kryptonplayer.action.STOP_TORRENT_EXTRACT"
        const val EXTRA_INFO_HASH = "extra_info_hash"

        private const val NOTIFICATION_THROTTLE_MS = 750L
        private const val IDLE_STOP_GRACE_MS = 2500L
        private const val WAKELOCK_TIMEOUT_MS = 6 * 60 * 60 * 1000L

        @Volatile
        var isRunning: Boolean = false
            internal set

        fun start(context: Context) {
            if (isRunning) return
            try {
                val intent = Intent(context, TorrentExtractService::class.java).apply {
                    action = ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                isRunning = true
            } catch (e: Exception) {
                isRunning = false
                Logger.logError(TAG, "Failed to start TorrentExtractService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            if (!isRunning) return
            try {
                context.stopService(Intent(context, TorrentExtractService::class.java))
                isRunning = false
            } catch (e: Exception) {
                Logger.logError(TAG, "Failed to stop TorrentExtractService: ${e.message}")
            }
        }
    }

    @Inject
    lateinit var torrentSessionManager: TorrentSessionManager

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isForegroundStarted = false
    private var lastNotificationUpdateMs = 0L

    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        createNotificationChannel()
        acquireLocks()
        startInitialForeground()
        observeActiveDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        acquireLocks()
        startInitialForeground()

        when (intent?.action) {
            ACTION_CANCEL -> {
                val infoHash = intent.getStringExtra(EXTRA_INFO_HASH)
                if (!infoHash.isNullOrBlank() && ::torrentSessionManager.isInitialized) {
                    torrentSessionManager.pauseOrCancel(infoHash, deleteFiles = false)
                }
            }
            ACTION_CANCEL_ALL -> {
                if (::torrentSessionManager.isInitialized) {
                    torrentSessionManager.activeDownloadsFlow.value.keys.toList().forEach { hash ->
                        torrentSessionManager.pauseOrCancel(hash, deleteFiles = false)
                    }
                }
            }
            ACTION_STOP -> {
                stopForegroundSafely()
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        if (::torrentSessionManager.isInitialized) {
            runCatching {
                torrentSessionManager.activeDownloadsFlow.value.keys.toList().forEach { hash ->
                    torrentSessionManager.pauseOrCancel(hash, deleteFiles = false)
                }
            }
        }
        stopForegroundSafely()
        stopSelf(startId)
    }

    override fun onDestroy() {
        super.onDestroy()
        isRunning = false
        serviceScope.cancel()
        releaseLocks()
        isForegroundStarted = false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startInitialForeground() {
        if (isForegroundStarted) return
        val notification = buildInitialNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } catch (e: Exception) {
            Logger.logError(TAG, "Failed to promote service to foreground: ${e.message}")
            stopSelf()
        }
    }

    private fun stopForegroundSafely() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        isForegroundStarted = false
    }

    private fun observeActiveDownloads() {
        serviceScope.launch {
            if (!::torrentSessionManager.isInitialized) {
                stopForegroundSafely()
                stopSelf()
                return@launch
            }

            torrentSessionManager.activeDownloadsFlow.collectLatest { activeMap ->
                val snapshots = activeMap.values.toList()
                if (snapshots.isNotEmpty()) {
                    updateNotification(snapshots)
                } else {
                    delay(IDLE_STOP_GRACE_MS)
                    if (torrentSessionManager.activeDownloadsFlow.value.isEmpty()) {
                        stopForegroundSafely()
                        stopSelf()
                    }
                }
            }
        }
    }

    private fun updateNotification(snapshots: List<TorrentProgressSnapshot>) {
        val now = System.currentTimeMillis()
        if (now - lastNotificationUpdateMs < NOTIFICATION_THROTTLE_MS) return
        lastNotificationUpdateMs = now

        val notification = if (snapshots.size == 1) {
            buildSingleNotification(snapshots.first())
        } else {
            buildMultiNotification(snapshots)
        }

        runCatching {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildSingleNotification(snapshot: TorrentProgressSnapshot): Notification {
        val packName = torrentSessionManager.getCachedMetadata(snapshot.infoHash)?.name
            ?: snapshot.infoHash.take(12)
        val progressPercent = (snapshot.progress * 100f).toInt().coerceIn(0, 100)
        val isIndeterminate = snapshot.totalWantedBytes <= 0L

        val speedPart = if (snapshot.downloadRateBytesPerSec > 0L) {
            " • ${formatBytes(snapshot.downloadRateBytesPerSec)}/s"
        } else {
            ""
        }
        val sizePart = if (snapshot.totalWantedBytes > 0L) {
            "${formatBytes(snapshot.totalWantedDoneBytes)} / ${formatBytes(snapshot.totalWantedBytes)}"
        } else {
            snapshot.state
        }

        val cancelPendingIntent = createServicePendingIntent(
            action = ACTION_CANCEL,
            infoHash = snapshot.infoHash,
            requestCode = 301,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(packName)
            .setContentText("$sizePart$speedPart")
            .setSubText("Extracting torrent")
            .setProgress(100, progressPercent, isIndeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createContentIntent())
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel",
                cancelPendingIntent,
            )
            .build()
    }

    private fun buildMultiNotification(snapshots: List<TorrentProgressSnapshot>): Notification {
        val totalWanted = snapshots.sumOf { it.totalWantedBytes }
        val totalDone = snapshots.sumOf { it.totalWantedDoneBytes }
        val totalSpeed = snapshots.sumOf { it.downloadRateBytesPerSec }
        val progressPercent = if (totalWanted > 0L) {
            ((totalDone.toFloat() / totalWanted.toFloat()) * 100f).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val speedPart = if (totalSpeed > 0L) " • ${formatBytes(totalSpeed)}/s" else ""
        val sizePart = if (totalWanted > 0L) {
            "${formatBytes(totalDone)} / ${formatBytes(totalWanted)}"
        } else {
            "${snapshots.size} active transfers"
        }

        val cancelAllPendingIntent = createServicePendingIntent(
            action = ACTION_CANCEL_ALL,
            infoHash = null,
            requestCode = 302,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Extracting ${snapshots.size} torrent transfers")
            .setContentText("$sizePart$speedPart")
            .setSubText("Krypton Player")
            .setProgress(100, progressPercent, totalWanted <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createContentIntent())
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "Cancel All",
                cancelAllPendingIntent,
            )
            .build()
    }

    private fun buildInitialNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Krypton Player Torrent")
            .setContentText("Preparing torrent transfer...")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createContentIntent())
            .build()
    }

    private fun createServicePendingIntent(
        action: String,
        infoHash: String?,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(this, TorrentExtractService::class.java).apply {
            this.action = action
            if (infoHash != null) putExtra(EXTRA_INFO_HASH, infoHash)
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createContentIntent(): PendingIntent {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, Class.forName("dev.roxy.kryptonplayer.MainActivity"))
        launchIntent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP,
        )
        return PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Torrent Extraction",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Ongoing torrent extraction and file downloads"
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = powerManager?.newWakeLock(
                    PowerManager.PARTIAL_WAKE_LOCK,
                    "KryptonPlayer:TorrentExtractWakeLock",
                )?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(WAKELOCK_TIMEOUT_MS)
            }
        }

        runCatching {
            if (wifiLock == null) {
                val wifiManager = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                wifiLock = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    wifiManager?.createWifiLock(
                        WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                        "KryptonPlayer:TorrentExtractWifiLock",
                    )
                } else {
                    wifiManager?.createWifiLock(
                        WifiManager.WIFI_MODE_FULL,
                        "KryptonPlayer:TorrentExtractWifiLock",
                    )
                }?.apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) {
                wifiLock?.acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        runCatching {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        }
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }
}
