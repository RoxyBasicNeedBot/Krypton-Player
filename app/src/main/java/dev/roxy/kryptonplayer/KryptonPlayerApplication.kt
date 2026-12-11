package dev.roxy.kryptonplayer

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Build
import android.view.ViewTreeObserver
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.common.di.ApplicationScope
import dev.roxy.kryptonplayer.core.data.reporting.LogSanitizer
import dev.roxy.kryptonplayer.core.data.repository.PreferencesRepository
import dev.roxy.kryptonplayer.core.data.sandbox.TorrentSandbox
import dev.roxy.kryptonplayer.crash.CrashStorage

import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first

@HiltAndroidApp
class KryptonPlayerApplication : Application(), SingletonImageLoader.Factory {

    @Inject
    lateinit var preferencesRepository: dagger.Lazy<PreferencesRepository>

    @Inject
    lateinit var imageLoader: dagger.Lazy<ImageLoader>

    @Inject
    @ApplicationScope
    lateinit var applicationScope: CoroutineScope

    @Inject
    lateinit var tdlibManager: dagger.Lazy<dev.roxy.kryptonplayer.core.data.tdlib.TdlibManager>

    @Inject
    lateinit var networkTorrentBridge: dagger.Lazy<dev.roxy.kryptonplayer.core.data.torrent.NetworkTorrentBridge>

    override fun onCreate() {
        super.onCreate()
        if (TorrentSandbox.isSandboxProcess()) return

        val processName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getProcessName().orEmpty()
        } else {
            packageName
        }
        AppDiagnosticsHub.init(
            context = applicationContext,
            processName = processName,
            sanitizer = LogSanitizer::sanitize,
        )

        val previousUncaughtHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { AppDiagnosticsHub.recordFatalSync(thread.name, throwable) }
            runCatching { CrashStorage.saveCrash(applicationContext, throwable, thread.name, isAnr = false) }
            previousUncaughtHandler?.uncaughtException(thread, throwable)
        }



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



        // Track Activity lifecycle & window focus transitions globally across the entire app for advanced Dump Logs
        val windowFocusListeners = java.util.WeakHashMap<android.app.Activity, ViewTreeObserver.OnWindowFocusChangeListener>()
        registerActivityLifecycleCallbacks(object : android.app.Application.ActivityLifecycleCallbacks {
            private fun recordWindowState(activity: android.app.Activity, state: String) {
                val decor = activity.window?.decorView
                val sizeStr = if (decor != null && decor.width > 0 && decor.height > 0) {
                    "${decor.width}x${decor.height}"
                } else {
                    ""
                }
                val isMultiWindow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInMultiWindowMode
                val isPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity.isInPictureInPictureMode
                AppDiagnosticsHub.recordWindowLifecycle(
                    activityName = activity.javaClass.simpleName,
                    lifecycleState = state,
                    processName = processName,
                    windowSize = sizeStr,
                    multiWindow = isMultiWindow,
                    pip = isPip,
                )
            }

            override fun onActivityCreated(activity: android.app.Activity, savedInstanceState: android.os.Bundle?) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Created")
                recordWindowState(activity, "Created")
                runCatching {
                    val decorView = activity.window?.decorView ?: return@runCatching
                    val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
                        val sizeStr = if (decorView.width > 0 && decorView.height > 0) {
                            "${decorView.width}x${decorView.height}"
                        } else {
                            ""
                        }
                        val isMultiWindow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInMultiWindowMode
                        val isPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activity.isInPictureInPictureMode
                        AppDiagnosticsHub.recordWindowFocus(
                            activityName = activity.javaClass.simpleName,
                            hasFocus = hasFocus,
                            windowSize = sizeStr,
                            multiWindow = isMultiWindow,
                            pip = isPip,
                        )
                    }
                    decorView.viewTreeObserver.addOnWindowFocusChangeListener(focusListener)
                    windowFocusListeners[activity] = focusListener
                }
            }
            override fun onActivityStarted(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Started")
                recordWindowState(activity, "Started")
                if (activity.javaClass.simpleName == "PlayerActivity") {
                    runCatching { com.google.firebase.inappmessaging.FirebaseInAppMessaging.getInstance().setMessagesSuppressed(true) }
                }
            }
            override fun onActivityResumed(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Resumed")
                recordWindowState(activity, "Resumed")
            }
            override fun onActivityPaused(activity: android.app.Activity) {
                recordWindowState(activity, "Paused")
            }
            override fun onActivityStopped(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Stopped")
                recordWindowState(activity, "Stopped")
                if (activity.javaClass.simpleName == "PlayerActivity") {
                    runCatching { com.google.firebase.inappmessaging.FirebaseInAppMessaging.getInstance().setMessagesSuppressed(false) }
                }
            }
            override fun onActivitySaveInstanceState(activity: android.app.Activity, outState: android.os.Bundle) {}
            override fun onActivityDestroyed(activity: android.app.Activity) {
                CrashBreadcrumbs.recordActivity(activity.javaClass.simpleName, "Destroyed")
                recordWindowState(activity, "Destroyed")
                windowFocusListeners.remove(activity)?.let { listener ->
                    runCatching { activity.window?.decorView?.viewTreeObserver?.removeOnWindowFocusChangeListener(listener) }
                }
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
            runCatching { networkTorrentBridge.get() }
            runCatching { tdlibManager.get().initializeFromCachedSession() }
            try {
                val prefs = preferencesRepository.get().playerPreferences.first()
                val botToken = prefs.telegramBotToken.ifBlank { "" }
                val apiId = if (prefs.telegramApiId != 0) prefs.telegramApiId else 0
                val apiHash = prefs.telegramApiHash.ifBlank { "" }

                if (botToken.isNotBlank() && apiId != 0 && apiHash.isNotBlank()) {
                    tdlibManager.get().initialize(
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

    override fun newImageLoader(context: PlatformContext): ImageLoader = imageLoader.get()

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (TorrentSandbox.isSandboxProcess()) return
        val label = when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> "RUNNING_MODERATE"
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "RUNNING_LOW"
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "RUNNING_CRITICAL"
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "UI_HIDDEN"
            ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "BACKGROUND"
            ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "MODERATE"
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "COMPLETE"
            else -> "LEVEL_$level"
        }
        AppDiagnosticsHub.recordTrimMemory(level, label)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            imageLoader.get().memoryCache?.clear()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (TorrentSandbox.isSandboxProcess()) return
        AppDiagnosticsHub.recordWarning("Memory", "Application.onLowMemory() invoked", category = "SYS")
        imageLoader.get().memoryCache?.clear()
    }
}
