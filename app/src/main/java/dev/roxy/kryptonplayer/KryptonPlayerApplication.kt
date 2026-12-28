package dev.roxy.kryptonplayer

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.hilt.android.HiltAndroidApp
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.CrashReporter
import dev.roxy.kryptonplayer.core.common.CrashReporterSink
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.data.discord.DiscordPresenceManager
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository

import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

@HiltAndroidApp
class KryptonPlayerApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var preferencesRepository: PreferencesRepository

    @Inject
    lateinit var imageLoader: ImageLoader

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var tdlibManager: dev.roxy.kryptonplayer.core.data.tdlib.TdlibManager

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var discordPresenceManager: DiscordPresenceManager

    override fun onCreate() {
        super.onCreate()
        installCrashlyticsBridge()
        discordPresenceManager.observePlayback(playbackController.state)



        // Initialize Firebase App Check (Safe debug provider or permissive for sideloaded releases)
        try {
            val appCheck = com.google.firebase.appcheck.FirebaseAppCheck.getInstance()
            if (BuildConfig.DEBUG) {
                try {
                    val debugClass = Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                    val getInstance = debugClass.getMethod("getInstance")
                    val factory = getInstance.invoke(null) as com.google.firebase.appcheck.AppCheckProviderFactory
                    appCheck.installAppCheckProviderFactory(factory)
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}

        // Initialize Firebase Remote Config (USB_DEBUG_POLICY & WATCH_PARTY_ENABLED kill-switch)
        try {
            val remoteConfig = com.google.firebase.remoteconfig.FirebaseRemoteConfig.getInstance()
            val defaults = mapOf<String, Any>(
                "USB_DEBUG_POLICY" to "STRICT",
                "WATCH_PARTY_ENABLED" to true,
            )
            remoteConfig.setDefaultsAsync(defaults)
            remoteConfig.fetchAndActivate().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val policyStr = remoteConfig.getString("USB_DEBUG_POLICY")
                    dev.roxy.kryptonplayer.core.common.AppSecurityManager.currentUsbPolicy =
                        dev.roxy.kryptonplayer.core.common.UsbDebugPolicy.fromString(policyStr)
                    dev.roxy.kryptonplayer.core.common.AppSecurityManager.watchPartyEnabled =
                        remoteConfig.getBoolean("WATCH_PARTY_ENABLED")
                }
            }
        } catch (_: Exception) {}



        // Track Activity lifecycle transitions globally across the entire app for advanced Dump Logs
        registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Created")
            }
            override fun onActivityStarted(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Started")
                if (activity.javaClass.simpleName == "PlayerActivity") {
                    runCatching { com.google.firebase.inappmessaging.FirebaseInAppMessaging.getInstance().setMessagesSuppressed(true) }
                }
            }
            override fun onActivityResumed(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Resumed")
            }
            override fun onActivityPaused(activity: android.app.Activity) {}
            override fun onActivityStopped(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Stopped")
                if (activity.javaClass.simpleName == "PlayerActivity") {
                    runCatching { com.google.firebase.inappmessaging.FirebaseInAppMessaging.getInstance().setMessagesSuppressed(false) }
                }
            }
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Destroyed")
            }
        })

        // Initialize Firebase In-App Messaging (FIAM) & Performance Monitoring
        try {
            val fiam = com.google.firebase.inappmessaging.FirebaseInAppMessaging.getInstance()
            fiam.isAutomaticDataCollectionEnabled = true
        } catch (_: Exception) {}

        try {
            com.google.firebase.perf.FirebasePerformance.getInstance().isPerformanceCollectionEnabled = true
        } catch (_: Exception) {}

        // Initialize In-App Top Bar Announcement Manager (Remote Config & Firestore)
        try {
            dev.roxy.kryptonplayer.notification.FirebaseAnnouncementManager.initialize(this, applicationScope)
        } catch (_: Exception) {}

        // Initialize Firebase Cloud Messaging (Channel & Topic Subscription)
        try {
            dev.roxy.kryptonplayer.notification.FcmNotificationHelper.createNotificationChannel(this)
            val fcm = com.google.firebase.messaging.FirebaseMessaging.getInstance()
            fcm.subscribeToTopic("all")
            fcm.subscribeToTopic("announcements")
            fcm.token.addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val token = task.result
                    android.util.Log.d("KryptonPlayerApp", "FCM Device Token: $token")
                    val currentUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                    if (currentUser != null && token != null) {
                        com.google.firebase.firestore.FirebaseFirestore.getInstance()
                            .collection("users").document(currentUser.uid)
                            .set(
                                mapOf("fcmToken" to token, "lastTokenUpdate" to System.currentTimeMillis()),
                                com.google.firebase.firestore.SetOptions.merge()
                            )
                    }
                }
            }
        } catch (_: Exception) {}

        // Immediately restore any cached TDLib session on background IO thread without waiting for DataStore
        applicationScope.launch(Dispatchers.IO) {
            runCatching { tdlibManager.initializeFromCachedSession() }
            try {
                // playerPreferences is a StateFlow seeded with an empty default until DataStore loads;
                // wait briefly for persisted bot credentials instead of taking initialValue.
                val prefs = withTimeoutOrNull(10_000L) {
                    preferencesRepository.playerPreferences.first {
                        it.telegramBotToken.isNotBlank() &&
                            it.telegramApiId != 0 &&
                            it.telegramApiHash.isNotBlank()
                    }
                }
                if (prefs != null && !tdlibManager.isInitializedFor(prefs.telegramBotToken, prefs.telegramApiId, prefs.telegramApiHash)) {
                    tdlibManager.initialize(
                        botToken = prefs.telegramBotToken,
                        apiId = prefs.telegramApiId,
                        apiHash = prefs.telegramApiHash,
                    )
                }
            } catch (e: Exception) {
                if (e !is CancellationException) {
                    CrashReporter.recordException(e, "TDLib startup initialization failed")
                }
            }
        }
    }

    private fun installCrashlyticsBridge() {
        runCatching {
            val crashlytics = FirebaseCrashlytics.getInstance()
            crashlytics.setCrashlyticsCollectionEnabled(true)
            CrashReporter.install(
                object : CrashReporterSink {
                    override fun log(message: String) {
                        crashlytics.log(message)
                    }

                    override fun setCustomKey(key: String, value: String) {
                        crashlytics.setCustomKey(key, value)
                    }

                    override fun setCustomKey(key: String, value: Boolean) {
                        crashlytics.setCustomKey(key, value)
                    }

                    override fun setCustomKey(key: String, value: Int) {
                        crashlytics.setCustomKey(key, value)
                    }

                    override fun setCustomKey(key: String, value: Long) {
                        crashlytics.setCustomKey(key, value)
                    }

                    override fun setUserId(userId: String) {
                        crashlytics.setUserId(userId)
                    }

                    override fun recordException(throwable: Throwable) {
                        crashlytics.recordException(throwable)
                    }

                    override fun sendUnsentReports() {
                        crashlytics.sendUnsentReports()
                    }
                },
            )
            crashlytics.setCustomKey("app_version", BuildConfig.VERSION_NAME)
            crashlytics.setCustomKey("version_code", BuildConfig.VERSION_CODE)
            crashlytics.setCustomKey("build_type", BuildConfig.BUILD_TYPE)
            crashlytics.setCustomKey("device_abi", Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown")
            runCatching {
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.let { uid ->
                    crashlytics.setUserId(uid)
                }
            }
            reportHistoricalProcessExits(this)
            crashlytics.sendUnsentReports()
        }
    }

    private fun reportHistoricalProcessExits(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        applicationScope.launch(Dispatchers.IO) {
            runCatching {
                val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching
                val prefs = context.getSharedPreferences("crashlytics_exit_tracker", Context.MODE_PRIVATE)
                val lastReportedTs = prefs.getLong("last_reported_exit_ts", 0L)
                var maxSeenTs = lastReportedTs

                val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
                    .sortedBy { it.timestamp }
                var reportedAny = false
                for (exit in exits) {
                    if (exit.timestamp <= lastReportedTs) continue
                    if (exit.timestamp > maxSeenTs) maxSeenTs = exit.timestamp

                    val reasonLabel = when (exit.reason) {
                        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
                        ApplicationExitInfo.REASON_ANR -> "ANR"
                        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY_LMK"
                        ApplicationExitInfo.REASON_CRASH -> "CRASH_JVM"
                        else -> continue
                    }
                    val importance = exit.importance
                    val importanceLabel = formatExitImportance(importance)
                    val pssMb = exit.pss / 1024L
                    val rssMb = exit.rss / 1024L
                    val desc = exit.description.orEmpty().take(512)
                    val summary =
                        "HistoricalProcessExit[$reasonLabel] importance=$importanceLabel($importance) " +
                            "status=${exit.status} pss=${pssMb}MB rss=${rssMb}MB desc=$desc"

                    // Normal Android LMK eviction of background/cached processes is not an app OOM crash.
                    if (
                        exit.reason == ApplicationExitInfo.REASON_LOW_MEMORY &&
                        importance >= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE
                    ) {
                        CrashReporter.log(summary)
                        continue
                    }

                    val traceSnippet = if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                        runCatching {
                            exit.traceInputStream?.bufferedReader()?.use { reader ->
                                reader.readText().take(2048)
                            }.orEmpty()
                        }.getOrDefault("")
                    } else {
                        ""
                    }

                    CrashReporter.setKey("prev_exit_reason", reasonLabel)
                    CrashReporter.setKey("prev_exit_importance", "$importanceLabel($importance)")
                    CrashReporter.setKey("prev_exit_pss_mb", pssMb)
                    CrashReporter.setKey("prev_exit_rss_mb", rssMb)
                    CrashReporter.setKey("prev_exit_status", exit.status)
                    CrashReporter.recordException(
                        RuntimeException(summary),
                        if (traceSnippet.isNotBlank()) "$summary\n$traceSnippet" else summary,
                    )
                    reportedAny = true
                }

                if (maxSeenTs > lastReportedTs) {
                    prefs.edit().putLong("last_reported_exit_ts", maxSeenTs).apply()
                    if (reportedAny) {
                        CrashReporter.sendUnsentReports()
                    }
                }
            }
        }
    }

    private fun formatExitImportance(importance: Int): String = when (importance) {
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "FOREGROUND"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "FOREGROUND_SERVICE"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "VISIBLE"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "PERCEPTIBLE"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "SERVICE"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_CANT_SAVE_STATE -> "CANT_SAVE_STATE"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "CACHED"
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE -> "GONE"
        else -> "OTHER"
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
            level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        ) {
            imageLoader.memoryCache?.clear()
            dev.roxy.kryptonplayer.core.data.tdlib.MinithumbnailDecoder.clearCache()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        imageLoader.memoryCache?.clear()
        dev.roxy.kryptonplayer.core.data.tdlib.MinithumbnailDecoder.clearCache()
    }
}
