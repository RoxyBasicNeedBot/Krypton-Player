package dev.roxy.kryptonplayer.core.data.network.extractor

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
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.roxy.kryptonplayer.core.data.R as coreDataR
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Foreground service keeping Network Stream downloads running reliably in the background
 * (with WakeLock + WifiLock) and showing Pause / Resume / Cancel controls when notifications
 * are enabled in Network Stream settings.
 */
class NetworkStreamDownloadService : Service() {

    companion object {
        private const val TAG = "NetStreamDownloadSvc"
        const val CHANNEL_ID = "krypton_network_stream_downloads"
        const val NOTIFICATION_ID = 10002
        private const val PAUSED_NOTIFICATION_ID = 10003

        const val ACTION_START = "dev.roxy.kryptonplayer.action.NS_START_DOWNLOAD_SERVICE"
        const val ACTION_PAUSE = "dev.roxy.kryptonplayer.action.NS_PAUSE_DOWNLOAD"
        const val ACTION_RESUME = "dev.roxy.kryptonplayer.action.NS_RESUME_DOWNLOAD"
        const val ACTION_CANCEL = "dev.roxy.kryptonplayer.action.NS_CANCEL_DOWNLOAD"
        const val ACTION_PAUSE_ALL = "dev.roxy.kryptonplayer.action.NS_PAUSE_ALL_DOWNLOADS"
        const val ACTION_RESUME_ALL = "dev.roxy.kryptonplayer.action.NS_RESUME_ALL_DOWNLOADS"
        const val ACTION_CANCEL_ALL = "dev.roxy.kryptonplayer.action.NS_CANCEL_ALL_DOWNLOADS"
        const val ACTION_STOP = "dev.roxy.kryptonplayer.action.NS_STOP_DOWNLOAD_SERVICE"

        const val EXTRA_ID = "extra_ns_download_id"

        @Volatile
        var isRunning = false
            internal set

        fun start(context: Context) {
            if (!NetworkStreamDownloader.isNotificationsEnabled(context)) return
            if (isRunning) return
            try {
                val intent = Intent(context.applicationContext, NetworkStreamDownloadService::class.java).apply {
                    action = ACTION_START
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(intent)
                } else {
                    context.applicationContext.startService(intent)
                }
                isRunning = true
            } catch (e: Exception) {
                isRunning = false
                Log.w(TAG, "Failed to start NetworkStreamDownloadService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                context.applicationContext.stopService(Intent(context.applicationContext, NetworkStreamDownloadService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Failed to stop NetworkStreamDownloadService: ${e.message}")
            }
            isRunning = false
        }

        fun onNotificationPreferenceChanged(context: Context, enabled: Boolean) {
            val appContext = context.applicationContext
            if (enabled) {
                if (NetworkStreamDownloader.hasRunningDownloads()) {
                    start(appContext)
                }
            } else {
                val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
                nm?.cancel(PAUSED_NOTIFICATION_ID)
                if (isRunning) {
                    stop(appContext)
                }
            }
        }

        fun showCompletionNotification(context: Context, title: String, id: String) {
            if (!NetworkStreamDownloader.isNotificationsEnabled(context)) return
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                ensureChannel(nm)
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
                    .setContentTitle("Download complete")
                    .setContentText(title)
                    .setSubText("Network Stream")
                    .setAutoCancel(true)
                    .setOngoing(false)
                    .setOnlyAlertOnce(true)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(createLaunchPendingIntent(context))
                    .build()
                nm.notify(("ns_done_$id").hashCode(), notification)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to show completion notification: ${e.message}")
            }
        }

        fun showFailureNotification(context: Context, title: String, reason: String, id: String) {
            if (!NetworkStreamDownloader.isNotificationsEnabled(context)) return
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
                ensureChannel(nm)
                val retryPi = createServiceActionIntent(context, ACTION_RESUME, id, 400 + (id.hashCode() and 0xFF))
                val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
                    .setContentTitle("Download failed: $title")
                    .setContentText(reason)
                    .setSubText("Network Stream")
                    .setAutoCancel(true)
                    .setOngoing(false)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setContentIntent(createLaunchPendingIntent(context))
                    .addAction(android.R.drawable.ic_popup_sync, "Retry", retryPi)
                    .build()
                nm.notify(("ns_fail_$id").hashCode(), notification)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to show failure notification: ${e.message}")
            }
        }

        private fun ensureChannel(nm: NotificationManager) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Network Stream Downloads",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Ongoing network stream downloads, progress, and pause/resume controls"
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }

        private fun createLaunchPendingIntent(context: Context): PendingIntent {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: Intent()
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            return PendingIntent.getActivity(
                context,
                10002,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        private fun createServiceActionIntent(
            context: Context,
            action: String,
            id: String?,
            requestCode: Int,
        ): PendingIntent {
            val intent = Intent(context.applicationContext, NetworkStreamDownloadService::class.java).apply {
                this.action = action
                if (id != null) putExtra(EXTRA_ID, id)
            }
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    context.applicationContext,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                PendingIntent.getService(
                    context.applicationContext,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
        }
    }

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var isForegroundStarted = false
    private var lastUpdateMs = 0L
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.let(::ensureChannel)
        startInitialForeground()
        acquireLocks()
        observeDownloads()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Always satisfy Android 8+ startForeground contract first before handling stop/actions.
        startInitialForeground()
        val action = intent?.action
        when (action) {
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_ID)?.let { NetworkStreamDownloader.pause(this, it) }
            ACTION_RESUME -> intent.getStringExtra(EXTRA_ID)?.let { NetworkStreamDownloader.resume(this, it) }
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_ID)?.let { NetworkStreamDownloader.cancel(it, this) }
            ACTION_PAUSE_ALL -> NetworkStreamDownloader.pauseAll(this)
            ACTION_RESUME_ALL -> NetworkStreamDownloader.resumeAll(this)
            ACTION_CANCEL_ALL -> NetworkStreamDownloader.cancelAll(this)
            ACTION_STOP -> {
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        if (!NetworkStreamDownloader.isNotificationsEnabled(this)) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(NOTIFICATION_ID)
            nm?.cancel(PAUSED_NOTIFICATION_ID)
            stopForegroundSafely()
            stopSelf()
        } else {
            acquireLocks()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        runCatching { NetworkStreamDownloader.pauseAll(this) }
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
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (nm != null) ensureChannel(nm)
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
            .setContentTitle("Preparing download…")
            .setSubText("Network Stream")
            .setProgress(100, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createLaunchPendingIntent(this))
            .build()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            isForegroundStarted = true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enter foreground: ${e.message}")
            stopSelf()
        }
    }

    private fun stopForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (e: Exception) {
            Log.w(TAG, "stopForeground error: ${e.message}")
        }
        isForegroundStarted = false
    }

    private fun observeDownloads() {
        serviceScope.launch {
            NetworkStreamDownloader.downloads.collect { items ->
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                if (!NetworkStreamDownloader.isNotificationsEnabled(this@NetworkStreamDownloadService)) {
                    nm?.cancel(NOTIFICATION_ID)
                    nm?.cancel(PAUSED_NOTIFICATION_ID)
                    stopForegroundSafely()
                    stopSelf()
                    return@collect
                }

                val running = items.filter { it.status == NetworkDownloadStatus.DOWNLOADING }
                val paused = items.filter { it.status == NetworkDownloadStatus.PAUSED }

                when {
                    running.isNotEmpty() -> {
                        nm?.cancel(PAUSED_NOTIFICATION_ID)
                        val now = System.currentTimeMillis()
                        if (now - lastUpdateMs >= 650L || lastUpdateMs == 0L) {
                            lastUpdateMs = now
                            val notification = if (running.size == 1) {
                                buildSingleRunningNotification(running.first())
                            } else {
                                buildMultiRunningNotification(running)
                            }
                            nm?.notify(NOTIFICATION_ID, notification)
                        }
                    }
                    paused.isNotEmpty() -> {
                        // Drop foreground lock while paused so Android doesn't hit dataSync timeout or drain battery.
                        releaseLocks()
                        stopForegroundSafely()
                        nm?.notify(PAUSED_NOTIFICATION_ID, buildPausedNotification(paused))
                        stopSelf()
                    }
                    else -> {
                        nm?.cancel(PAUSED_NOTIFICATION_ID)
                        delay(1500L)
                        if (!NetworkStreamDownloader.hasRunningDownloads()) {
                            stopForegroundSafely()
                            stopSelf()
                        }
                    }
                }
            }
        }
    }

    private fun buildSingleRunningNotification(item: NetworkDownloadItem): Notification {
        val progressInt = if (item.totalBytes > 0L) {
            ((item.downloadedBytes * 100L) / item.totalBytes).toInt().coerceIn(0, 100)
        } else {
            0
        }
        val indeterminate = item.totalBytes <= 0L
        val sizeText = if (item.totalBytes > 0L) {
            "${NetworkStreamDownloader.formatFileSize(item.downloadedBytes)} / ${NetworkStreamDownloader.formatFileSize(item.totalBytes)}"
        } else {
            NetworkStreamDownloader.formatFileSize(item.downloadedBytes)
        }
        val speedText = if (item.speedBytesPerSec > 0L) " • ${NetworkStreamDownloader.formatFileSize(item.speedBytesPerSec)}/s" else ""
        val pausePi = createServiceActionIntent(this, ACTION_PAUSE, item.id, 301)
        val cancelPi = createServiceActionIntent(this, ACTION_CANCEL, item.id, 302)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
            .setContentTitle(item.title)
            .setContentText("$sizeText$speedText")
            .setSubText(item.destination.label)
            .setProgress(100, progressInt, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createLaunchPendingIntent(this))
            .addAction(android.R.drawable.ic_media_pause, "Pause", pausePi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPi)
            .build()
    }

    private fun buildMultiRunningNotification(items: List<NetworkDownloadItem>): Notification {
        val totalDone = items.sumOf { it.downloadedBytes }
        val totalSize = items.sumOf { if (it.totalBytes > 0L) it.totalBytes else 0L }
        val totalSpeed = items.sumOf { it.speedBytesPerSec }
        val indeterminate = totalSize <= 0L
        val progressInt = if (totalSize > 0L) ((totalDone * 100L) / totalSize).toInt().coerceIn(0, 100) else 0
        val speedText = if (totalSpeed > 0L) " • ${NetworkStreamDownloader.formatFileSize(totalSpeed)}/s" else ""
        val sizeText = if (totalSize > 0L) {
            "${NetworkStreamDownloader.formatFileSize(totalDone)} / ${NetworkStreamDownloader.formatFileSize(totalSize)}"
        } else {
            "${items.size} active downloads"
        }
        val pauseAllPi = createServiceActionIntent(this, ACTION_PAUSE_ALL, null, 311)
        val cancelAllPi = createServiceActionIntent(this, ACTION_CANCEL_ALL, null, 312)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
            .setContentTitle("Downloading ${items.size} streams")
            .setContentText("$sizeText$speedText")
            .setSubText("Network Stream")
            .setProgress(100, progressInt, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createLaunchPendingIntent(this))
            .addAction(android.R.drawable.ic_media_pause, "Pause All", pauseAllPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel All", cancelAllPi)
            .build()
    }

    private fun buildPausedNotification(paused: List<NetworkDownloadItem>): Notification {
        val single = paused.singleOrNull()
        val title = single?.title ?: "${paused.size} downloads paused"
        val sizeText = if (single != null && single.totalBytes > 0L) {
            "${NetworkStreamDownloader.formatFileSize(single.downloadedBytes)} / ${NetworkStreamDownloader.formatFileSize(single.totalBytes)} • Paused"
        } else if (single != null) {
            "${NetworkStreamDownloader.formatFileSize(single.downloadedBytes)} • Paused"
        } else {
            "Tap Resume to continue downloading"
        }
        val resumePi = if (single != null) {
            createServiceActionIntent(this, ACTION_RESUME, single.id, 321)
        } else {
            createServiceActionIntent(this, ACTION_RESUME_ALL, null, 321)
        }
        val cancelPi = if (single != null) {
            createServiceActionIntent(this, ACTION_CANCEL, single.id, 322)
        } else {
            createServiceActionIntent(this, ACTION_CANCEL_ALL, null, 322)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(coreDataR.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(sizeText)
            .setSubText("Network Stream")
            .setOngoing(false)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(createLaunchPendingIntent(this))
            .addAction(android.R.drawable.ic_media_play, if (single != null) "Resume" else "Resume All", resumePi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelPi)
            .build()
    }

    private fun acquireLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
                wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KryptonPlayer:NetworkStreamDownload")
                    ?.apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L)
            }
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm?.createWifiLock(mode, "KryptonPlayer:NetworkStreamWifi")
                    ?.apply { setReferenceCounted(false) }
            }
            if (wifiLock?.isHeld == false) {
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
}
