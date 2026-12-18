package dev.roxy.kryptonplayer

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.data.discord.DiscordPresenceManager
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository

import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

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

        // Initialize Firebase Remote Config (USB_DEBUG_POLICY switch)
        try {
            val remoteConfig = com.google.firebase.remoteconfig.FirebaseRemoteConfig.getInstance()
            val defaults = mapOf("USB_DEBUG_POLICY" to "STRICT")
            remoteConfig.setDefaultsAsync(defaults)
            remoteConfig.fetchAndActivate().addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val policyStr = remoteConfig.getString("USB_DEBUG_POLICY")
                    dev.roxy.kryptonplayer.core.common.AppSecurityManager.currentUsbPolicy =
                        dev.roxy.kryptonplayer.core.common.UsbDebugPolicy.fromString(policyStr)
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
                val prefs = preferencesRepository.playerPreferences.first()
                val botToken = prefs.telegramBotToken.ifBlank { "" }
                val apiId = if (prefs.telegramApiId != 0) prefs.telegramApiId else 0
                val apiHash = prefs.telegramApiHash.ifBlank { "" }

                if (botToken.isNotBlank() && apiId != 0 && apiHash.isNotBlank()) {
                    tdlibManager.initialize(
                        botToken = botToken,
                        apiId = apiId,
                        apiHash = apiHash
                    )
                }
            } catch (e: Exception) {
                // Ignore cancellation or startup errors
            }
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            imageLoader.memoryCache?.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        imageLoader.memoryCache?.clear()
    }
}
