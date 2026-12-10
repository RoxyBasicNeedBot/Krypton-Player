package dev.roxy.kryptonplayer.core.data.reporting

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import androidx.core.content.ContextCompat
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsSnapshot
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceSpecs(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val androidVersion: String,
    val sdkInt: Int,
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val supportedAbis: List<String>,
    val freeRamMb: Long,
    val totalRamMb: Long,
    val maxHeapMb: Long,
    val freeInternalStorageMb: Long,
    val networkSummary: String = "Unknown",
    val mediaPermissionSummary: String = "Unknown",
    val usedHeapMb: Long = 0L,
)

/**
 * Central aggregator that collects device specs, network/permission health, active window &
 * navigation hierarchy, HTTP/API health & failures, caught/uncaught errors, MPV video/surface/track/log
 * diagnostics, TDLib session/streaming state, persistent disk journal, and sanitized logcat into
 * unified reports and GitHub issues.
 */
object AppLogCollector {

    private const val MAX_GITHUB_MARKDOWN_CHARS = 58_000
    private const val MAX_DESCRIPTION_CHARS = 6_000
    private const val MAX_DIAGNOSTICS_CHARS = 12_000
    private const val MAX_BREADCRUMBS_CHARS = 8_000
    private const val LOGCAT_TRUNCATION_BANNER = "... [older log lines truncated to stay within GitHub issue body limit] ..."

    fun collectDeviceSpecs(context: Context): DeviceSpecs {
        val pm = context.packageManager
        val pkgName = context.packageName
        val (verName, verCode) = try {
            val pInfo = pm.getPackageInfo(pkgName, 0)
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
            Pair(pInfo.versionName ?: "1.0.0", code)
        } catch (_: Exception) {
            Pair("1.0.0", 1L)
        }

        val runtime = Runtime.getRuntime()
        val maxHeapMb = runtime.maxMemory() / 1024 / 1024
        val usedHeapMb = ((runtime.totalMemory() - runtime.freeMemory()) / 1024 / 1024).coerceAtLeast(0L)

        var totalRamMb = runtime.totalMemory() / 1024 / 1024
        var freeRamMb = runtime.freeMemory() / 1024 / 1024

        try {
            val actManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (actManager != null) {
                val memInfo = ActivityManager.MemoryInfo()
                actManager.getMemoryInfo(memInfo)
                totalRamMb = memInfo.totalMem / 1024 / 1024
                freeRamMb = memInfo.availMem / 1024 / 1024
            }
        } catch (_: Exception) {}

        val freeStorageMb = try {
            val stat = StatFs(context.filesDir.absolutePath)
            (stat.availableBlocksLong * stat.blockSizeLong) / 1024 / 1024
        } catch (_: Exception) {
            -1L
        }

        val abis = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Build.SUPPORTED_ABIS.toList()
        } else {
            @Suppress("DEPRECATION")
            listOf(Build.CPU_ABI, Build.CPU_ABI2).filter { it.isNotBlank() }
        }

        return DeviceSpecs(
            appName = "Krypton Player",
            packageName = pkgName,
            versionName = verName,
            versionCode = verCode,
            androidVersion = Build.VERSION.RELEASE ?: "Unknown",
            sdkInt = Build.VERSION.SDK_INT,
            brand = Build.BRAND,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            device = Build.DEVICE,
            supportedAbis = abis,
            freeRamMb = freeRamMb,
            totalRamMb = totalRamMb,
            maxHeapMb = maxHeapMb,
            freeInternalStorageMb = freeStorageMb,
            networkSummary = inspectNetworkSummary(context),
            mediaPermissionSummary = inspectPermissionSummary(context),
            usedHeapMb = usedHeapMb,
        )
    }

    private fun inspectNetworkSummary(context: Context): String {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "Unavailable"
            val network = cm.activeNetwork ?: return "Offline (no active network)"
            val caps = cm.getNetworkCapabilities(network) ?: return "Connected (unknown transport)"
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WiFi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                else -> "Other"
            }
            val validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val unmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            "$transport (validated=$validated, unmetered=$unmetered)"
        } catch (_: Exception) {
            "Unavailable"
        }
    }

    private fun inspectPermissionSummary(context: Context): String {
        fun granted(perm: String): Boolean =
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

        val mediaPart = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val video = granted(Manifest.permission.READ_MEDIA_VIDEO)
                val images = granted(Manifest.permission.READ_MEDIA_IMAGES)
                val selected = granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                "VIDEO=$video, IMAGES=$images, VISUAL_SELECTED=$selected"
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val video = granted(Manifest.permission.READ_MEDIA_VIDEO)
                val images = granted(Manifest.permission.READ_MEDIA_IMAGES)
                "VIDEO=$video, IMAGES=$images"
            }
            else -> {
                val read = granted(Manifest.permission.READ_EXTERNAL_STORAGE)
                val write = granted(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                "READ_EXT=$read, WRITE_EXT=$write"
            }
        }
        val notifPart = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ", NOTIF=${granted(Manifest.permission.POST_NOTIFICATIONS)}"
        } else {
            ""
        }
        return "$mediaPart$notifPart"
    }

    fun formatDeviceSpecsMarkdown(specs: DeviceSpecs): String {
        return buildString {
            appendLine("- **App Version**: ${specs.versionName} (${specs.versionCode})")
            appendLine("- **Package**: ${specs.packageName}")
            appendLine("- **Android Version**: Android ${specs.androidVersion} (API ${specs.sdkInt})")
            appendLine("- **Device**: ${specs.manufacturer} ${specs.model} (${specs.brand} / ${specs.device})")
            appendLine("- **CPU ABI**: ${specs.supportedAbis.joinToString(", ")}")
            appendLine("- **Heap / RAM**: Heap ${specs.usedHeapMb}/${specs.maxHeapMb}MB · System ${specs.freeRamMb}/${specs.totalRamMb}MB free")
            if (specs.freeInternalStorageMb > 0) {
                appendLine("- **Free Internal Storage**: ${specs.freeInternalStorageMb}MB")
            }
            appendLine("- **Network**: ${specs.networkSummary}")
            appendLine("- **Permissions**: ${specs.mediaPermissionSummary}")
        }.trimEnd()
    }

    fun readLatestCrashSummary(context: Context): String {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences("arch_crash_reports_pref", Context.MODE_PRIVATE)
            if (!prefs.getBoolean("has_crash", false)) {
                val latestFile = File(File(context.applicationContext.filesDir, "crash_reports"), "latest_crash.txt")
                return@runCatching if (latestFile.exists() && latestFile.length() > 0L) {
                    LogSanitizer.sanitizeAll(latestFile.readText(Charsets.UTF_8).take(2200)).trim()
                } else {
                    ""
                }
            }
            val ts = prefs.getLong("timestamp", 0L)
            val tsFormatted = if (ts > 0L) SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ts)) else "Unknown"
            val type = prefs.getString("type", "Unknown").orEmpty()
            val message = prefs.getString("message", "").orEmpty()
            val thread = prefs.getString("thread", "").orEmpty()
            val subsystem = prefs.getString("subsystem", "").orEmpty()
            val file = prefs.getString("culprit_file", "").orEmpty()
            val line = prefs.getInt("culprit_line", -1)
            val stack = prefs.getString("stack", "").orEmpty()
            LogSanitizer.sanitizeAll(
                buildString {
                    appendLine("Last Crash Time: $tsFormatted | ANR=${prefs.getBoolean("is_anr", false)}")
                    appendLine("Exception: $type: $message")
                    if (thread.isNotBlank() || subsystem.isNotBlank()) {
                        appendLine("Thread: $thread | Subsystem: $subsystem | Location: $file:$line")
                    }
                    if (stack.isNotBlank()) {
                        appendLine(stack.lines().take(18).joinToString("\n"))
                    }
                }.trimEnd()
            )
        }.getOrDefault("")
    }

    private fun formatWindowSummary(appSnap: AppDiagnosticsSnapshot): String {
        val uptimeSecs = ((System.currentTimeMillis() - appSnap.appStartTimeMs).coerceAtLeast(0L)) / 1000L
        return buildString {
            appendLine("- **Process / PID**: `${appSnap.processName.ifBlank { "main" }}` (PID=${appSnap.pid}, Uptime=${uptimeSecs}s, LastTrim=${appSnap.lastTrimMemoryLevel})")
            appendLine("- **Foreground Window**: `${appSnap.activeActivity}` (Size=${appSnap.activeWindowSize.ifBlank { "?" }}, PiP=${appSnap.isInPictureInPicture}, MultiWindow=${appSnap.isInMultiWindow})")
            appendLine("- **Active Nav Route**: `${appSnap.activeRoute}`")
            if (appSnap.openOverlays.isNotEmpty()) {
                val overlays = appSnap.openOverlays.joinToString("; ") { o ->
                    "${o.name}${if (o.screen.isNotBlank()) "@${o.screen}" else ""}${if (o.details.isNotBlank()) " (${o.details})" else ""}"
                }
                appendLine("- **Open Dialogs / Sheets**: $overlays")
            }
            if (appSnap.activeWindows.isNotEmpty()) {
                appendLine("- **Tracked Windows (${appSnap.activeWindows.size})**:")
                appSnap.activeWindows.take(6).forEach { w ->
                    appendLine("  - `${w.activityName}` state=${w.lifecycleState}, focus=${w.hasFocus}, size=${w.windowSize.ifBlank { "?" }}, pip=${w.inPictureInPicture}")
                }
            }
        }.trimEnd()
    }

    fun generateGitHubIssueMarkdown(
        context: Context,
        issueCategory: String,
        userDescription: String = "",
        fullLogcatText: String = "",
    ): String {
        AppDiagnosticsHub.setSanitizer(LogSanitizer::sanitize)
        val specs = collectDeviceSpecs(context)
        val diag = MediaDiagnosticsTracker.getDiagnostics()
        val appSnap = AppDiagnosticsHub.getSnapshot()
        val sanitizedCategory = LogSanitizer.sanitize(issueCategory).trim().ifBlank { "Bug Report" }
        val sanitizedDescription = LogSanitizer.sanitizeAll(userDescription).trim()
            .let { if (it.length > MAX_DESCRIPTION_CHARS) it.take(MAX_DESCRIPTION_CHARS) + "\n...(description truncated)" else it }
        val sanitizedDiagnostics = LogSanitizer.sanitizeAll(MediaDiagnosticsTracker.formatDiagnosticsMarkdown(maxEvents = 35)).trim()
            .let { if (it.length > MAX_DIAGNOSTICS_CHARS) truncateTrailingLines(it, MAX_DIAGNOSTICS_CHARS) else it }
        val sanitizedWindows = LogSanitizer.sanitizeAll(formatWindowSummary(appSnap)).trim()
        val sanitizedBreadcrumbs = LogSanitizer.sanitizeAll(CrashBreadcrumbs.dump()).trim()
            .let { if (it.length > MAX_BREADCRUMBS_CHARS) truncateTrailingLines(it, MAX_BREADCRUMBS_CHARS) else it }
        val sanitizedApiErrors = LogSanitizer.sanitizeAll(appSnap.apiStats.recentErrors.joinToString("\n")).trim()
        val sanitizedApiRequests = LogSanitizer.sanitizeAll(appSnap.apiStats.recentRequests.takeLast(40).joinToString("\n")).trim()
        val sanitizedCapturedErrors = LogSanitizer.sanitizeAll(appSnap.capturedErrors.joinToString("\n")).trim()
        val sanitizedWindowEvents = LogSanitizer.sanitizeAll(appSnap.windowEvents.joinToString("\n")).trim()
        val sanitizedMpvLogs = LogSanitizer.sanitizeAll(diag.mpvLogs.joinToString("\n")).trim()
        val sanitizedTdlibLogs = LogSanitizer.sanitizeAll(diag.tdlibEvents.joinToString("\n")).trim()
        val sanitizedPackLogs = LogSanitizer.sanitizeAll(diag.packEvents.joinToString("\n")).trim()
        val sanitizedCrash = readLatestCrashSummary(context)
        val sanitizedJournal = LogSanitizer.sanitizeAll(AppDiagnosticsHub.readPersistentJournal(context, maxChars = 12_000)).trim()
        val sanitizedLogcat = LogSanitizer.sanitizeAll(fullLogcatText).trim()

        val apiStats = appSnap.apiStats
        val totalApiErrs = apiStats.httpErrorCount + apiStats.networkErrorCount

        val prefix = buildString {
            appendLine("### Device, Network & App Specs")
            appendLine(formatDeviceSpecsMarkdown(specs))
            appendLine()

            appendLine("### Active App Windows & Navigation")
            appendLine(sanitizedWindows)
            appendLine()

            appendLine("### API & Network Telemetry")
            appendLine("- **API Requests**: ${apiStats.totalRequests} total | ${apiStats.successCount} ok | $totalApiErrs failed (http=${apiStats.httpErrorCount}, net=${apiStats.networkErrorCount}, failovers=${apiStats.failoverCount})")
            if (apiStats.lastFailedSummary.isNotBlank()) {
                appendLine("- **Last Failed API**: `${LogSanitizer.sanitize(apiStats.lastFailedSummary)}`")
            }
            appendLine()

            appendLine("### Failure Reason / Issue Summary")
            appendLine("- **Category**: $sanitizedCategory")
            if (sanitizedDescription.isNotBlank()) {
                appendLine("- **Description**: $sanitizedDescription")
            } else {
                appendLine("- **Description**: Please describe what happened and steps to reproduce.")
            }
            appendLine()

            if (sanitizedCrash.isNotBlank()) {
                appendLine("### Recent Recorded Crash / ANR")
                appendLine("<details><summary>Click to view Latest Persisted Crash Report</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedCrash, 3_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedApiErrors.isNotBlank()) {
                appendLine("### API & Network Errors (${apiStats.recentErrors.size})")
                appendLine("<details><summary>Click to view HTTP / Network Failures</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedApiErrors, 6_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedCapturedErrors.isNotBlank()) {
                appendLine("### Captured App Errors & Warnings (${appSnap.capturedErrors.size})")
                appendLine("<details><summary>Click to view Caught Exceptions, Coil, Subtitle & Engine Errors</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedCapturedErrors, 7_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedApiRequests.isNotBlank()) {
                appendLine("### Recent HTTP / API Calls (Last ${appSnap.apiStats.recentRequests.takeLast(40).size})")
                appendLine("<details><summary>Click to view HTTP Request Trace</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedApiRequests, 4_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            appendLine("### Media, MPV & TDLib Engine Diagnostics")
            appendLine(sanitizedDiagnostics)
            appendLine()

            if (sanitizedMpvLogs.isNotBlank()) {
                appendLine("### MPV Player Native Logs (${diag.mpvLogs.size})")
                appendLine("<details><summary>Click to view MPV Native Logs</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedMpvLogs, 5_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedTdlibLogs.isNotBlank()) {
                appendLine("### TDLib Session & Streaming Logs (${diag.tdlibEvents.size})")
                appendLine("<details><summary>Click to view TDLib Event Timeline</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedTdlibLogs, 6_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedPackLogs.isNotBlank()) {
                appendLine("### Torrent, Zip & Payload Router Logs (${diag.packEvents.size})")
                appendLine("<details><summary>Click to view Torrent / Zip / Network Explorer Trail</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedPackLogs, 5_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedWindowEvents.isNotBlank()) {
                appendLine("### Window Focus, PiP & Overlay Trail (${appSnap.windowEvents.size})")
                appendLine("<details><summary>Click to view Activity Windows & Focus Transitions</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedWindowEvents, 4_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedBreadcrumbs.isNotBlank() && sanitizedBreadcrumbs != "No recent actions recorded.") {
                appendLine("### App Activity & User Breadcrumbs")
                appendLine("<details><summary>Click to view Activity & UI Trail</summary>")
                appendLine()
                appendLine("```text")
                appendLine(sanitizedBreadcrumbs)
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            if (sanitizedJournal.isNotBlank()) {
                appendLine("### Persistent Cross-Session Event Journal")
                appendLine("<details><summary>Click to view Persistent Session Logs (survives restarts)</summary>")
                appendLine()
                appendLine("```text")
                appendLine(truncateTrailingLines(sanitizedJournal, 6_000))
                appendLine("```")
                appendLine("</details>")
                appendLine()
            }

            appendLine("### System & Playback Logs (Logcat Dump)")
            appendLine("<details><summary>Click to view Dump Log</summary>")
            appendLine()
            appendLine("```text")
        }

        val suffix = "\n```\n</details>\n"
        val logBudget = (MAX_GITHUB_MARKDOWN_CHARS - prefix.length - suffix.length).coerceAtLeast(0)

        val logContent = if (sanitizedLogcat.isNotBlank()) {
            truncateTrailingLines(sanitizedLogcat, logBudget)
        } else {
            "<!-- Full dump log copied to your clipboard. Paste here if needed. -->"
        }

        val result = prefix + logContent + suffix
        return if (result.length <= MAX_GITHUB_MARKDOWN_CHARS) {
            result
        } else {
            val safeBodyLimit = (MAX_GITHUB_MARKDOWN_CHARS - suffix.length).coerceAtLeast(0)
            prefix.take(safeBodyLimit) + suffix
        }
    }

    private fun truncateTrailingLines(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        if (maxChars <= 0) return ""
        val bannerWithNewline = "$LOGCAT_TRUNCATION_BANNER\n"
        if (maxChars <= bannerWithNewline.length) {
            return text.takeLast(maxChars)
        }

        val budget = maxChars - bannerWithNewline.length
        val lines = text.lines()
        val selected = ArrayList<String>()
        var usedChars = 0

        for (i in lines.lastIndex downTo 0) {
            val line = lines[i]
            val addition = if (selected.isEmpty()) line.length else line.length + 1
            if (usedChars + addition > budget) {
                break
            }
            selected.add(line)
            usedChars += addition
        }

        if (selected.isEmpty() && lines.isNotEmpty()) {
            return bannerWithNewline + lines.last().takeLast(budget)
        }

        return bannerWithNewline + selected.asReversed().joinToString("\n")
    }

    /**
     * Generates a complete plain-text diagnostic dump across ALL app windows, API requests/errors,
     * caught/uncaught exceptions, engines (MPV, TDLib, Torrent/Zip, Coil), and persistent journal
     * for `.txt` export, preview, and clipboard copy.
     */
    fun generateFullPlainTextDump(
        context: Context,
        issueSummary: String = "",
        logcatLines: List<LogcatEntry> = emptyList(),
    ): String {
        AppDiagnosticsHub.setSanitizer(LogSanitizer::sanitize)
        val specs = collectDeviceSpecs(context)
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val sanitizedSummary = LogSanitizer.sanitizeAll(issueSummary).trim()
        val sanitizedBreadcrumbs = LogSanitizer.sanitizeAll(CrashBreadcrumbs.dump()).trim()
        val mediaDiag = MediaDiagnosticsTracker.getDiagnostics()
        val appSnap = AppDiagnosticsHub.getSnapshot()
        val uptimeSecs = ((System.currentTimeMillis() - appSnap.appStartTimeMs).coerceAtLeast(0L)) / 1000L
        val crashSummary = readLatestCrashSummary(context)
        val persistentJournal = LogSanitizer.sanitizeAll(AppDiagnosticsHub.readPersistentJournal(context, maxChars = 60_000)).trim()

        val sanitizedWindowSection = LogSanitizer.sanitizeAll(
            buildString {
                appendLine("Process / PID: ${appSnap.processName.ifBlank { specs.packageName }} (PID=${appSnap.pid}, Uptime=${uptimeSecs}s)")
                appendLine("Foreground Activity: ${appSnap.activeActivity} (Size=${appSnap.activeWindowSize.ifBlank { "unknown" }}, Focus=${appSnap.activeWindows.firstOrNull { it.activityName == appSnap.activeActivity }?.hasFocus ?: true})")
                appendLine("Window Modes: PiP=${appSnap.isInPictureInPicture}, MultiWindow=${appSnap.isInMultiWindow}, LastTrimMemory=${appSnap.lastTrimMemoryLevel}")
                appendLine("Active Navigation Route: ${appSnap.activeRoute}")
                if (appSnap.openOverlays.isNotEmpty()) {
                    appendLine("Open Overlays / Dialogs / Sheets (${appSnap.openOverlays.size}):")
                    appSnap.openOverlays.forEach { o ->
                        appendLine("  - ${o.name} (screen=${o.screen.ifBlank { "?" }}, details=${o.details.ifBlank { "none" }})")
                    }
                } else {
                    appendLine("Open Overlays / Dialogs / Sheets: None currently tracked")
                }
                if (appSnap.activeWindows.isNotEmpty()) {
                    appendLine("Registered Activity Windows (${appSnap.activeWindows.size}):")
                    appSnap.activeWindows.forEach { w ->
                        appendLine("  - ${w.activityName} | state=${w.lifecycleState} | focus=${w.hasFocus} | size=${w.windowSize.ifBlank { "?" }} | pip=${w.inPictureInPicture} | mw=${w.inMultiWindow}")
                    }
                }
                if (appSnap.windowEvents.isNotEmpty()) {
                    appendLine("Recent Window & Focus Transitions (${appSnap.windowEvents.size}):")
                    appSnap.windowEvents.forEach { appendLine("  $it") }
                }
            }.trimEnd()
        )

        val sanitizedApiSection = LogSanitizer.sanitizeAll(
            buildString {
                val api = appSnap.apiStats
                val totalErr = api.httpErrorCount + api.networkErrorCount
                appendLine("API Summary: total=${api.totalRequests}, success=${api.successCount}, failed=$totalErr (httpErrors=${api.httpErrorCount}, networkErrors=${api.networkErrorCount}, failovers=${api.failoverCount})")
                if (api.lastFailedSummary.isNotBlank()) {
                    appendLine("Last Failed API: ${api.lastFailedSummary}")
                }
                if (api.recentErrors.isNotEmpty()) {
                    appendLine("API Errors Log (${api.recentErrors.size}):")
                    api.recentErrors.forEach { appendLine("  $it") }
                } else {
                    appendLine("API Errors Log: None")
                }
                if (api.recentRequests.isNotEmpty()) {
                    appendLine("Recent HTTP / API Requests (${api.recentRequests.size}):")
                    api.recentRequests.forEach { appendLine("  $it") }
                }
            }.trimEnd()
        )

        val sanitizedErrorsSection = LogSanitizer.sanitizeAll(
            buildString {
                if (appSnap.capturedErrors.isEmpty()) {
                    appendLine("No captured non-fatal errors or warnings.")
                } else {
                    appSnap.capturedErrors.forEach { appendLine(it) }
                }
            }.trimEnd()
        )

        val sanitizedMediaSection = LogSanitizer.sanitizeAll(
            buildString {
                appendLine("Active Media: ${mediaDiag.title}")
                appendLine("URI: ${mediaDiag.uriString}")
                appendLine("URI Scheme: ${mediaDiag.uriScheme}")
                appendLine("Is Local Source: ${mediaDiag.isLocalSource}")
                appendLine("Local File Size: ${mediaDiag.localFileSizeFormatted}")
                appendLine("MIME Type: ${mediaDiag.mimeType}")
                appendLine("Playback State: ${mediaDiag.playbackState} (isPlaying=${mediaDiag.isPlaying})")
                appendLine("Position / Duration: ${mediaDiag.positionMs / 1000}s / ${mediaDiag.durationMs / 1000}s")
                appendLine("Demuxer Cache: ${"%.2f".format(Locale.US, mediaDiag.mpvDemuxerCacheSecs)}s (pausedForCache=${mediaDiag.mpvPausedForCache})")
                appendLine("MPV Video Output (vo): ${mediaDiag.mpvVo} (configured=${mediaDiag.mpvVoConfigured})")
                appendLine("MPV Surface: attached=${mediaDiag.mpvSurfaceAttached}, size=${mediaDiag.mpvSurfaceSize}, firstFrame=${mediaDiag.mpvFirstFrameRendered}")
                appendLine("MPV Decoder (hwdec): active=${mediaDiag.mpvHwdecCurrent}, option=${mediaDiag.mpvHwdecOption}")
                appendLine("MPV Selected IDs: vid=${mediaDiag.mpvSelectedVid}, aid=${mediaDiag.mpvSelectedAid}, sid=${mediaDiag.mpvSelectedSid}")
                appendLine("Video Format: ${mediaDiag.videoCodec} (${mediaDiag.videoResolution} @ ${mediaDiag.frameRate}fps)")
                appendLine("Audio Output: ${mediaDiag.audioCodec} (${mediaDiag.audioChannels} channels, ${mediaDiag.audioSampleRate}Hz)")
                if (mediaDiag.mpvAudioOnlyAnomaly.isNotBlank()) {
                    appendLine("AUDIO-ONLY VIDEO ALERT: ${mediaDiag.mpvAudioOnlyAnomaly}")
                }
                if (mediaDiag.mpvTracksSummary.isNotEmpty()) {
                    appendLine("Track List (${mediaDiag.mpvTracksSummary.size}):")
                    mediaDiag.mpvTracksSummary.forEach { appendLine("  $it") }
                }
                if (mediaDiag.lastErrorCodeName.isNotBlank() || mediaDiag.lastErrorMessage.isNotBlank()) {
                    appendLine("Last Error Code: ${mediaDiag.lastErrorCodeName} (${mediaDiag.lastErrorCode})")
                    appendLine("Last Error Message: ${mediaDiag.lastErrorMessage}")
                    appendLine("HTTP Response Code: ${mediaDiag.httpResponseCode}")
                    appendLine("Root Cause: ${mediaDiag.lastErrorCause}")
                }
                if (mediaDiag.recentEvents.isNotEmpty()) {
                    appendLine("Media Events Timeline (${mediaDiag.recentEvents.size}):")
                    mediaDiag.recentEvents.forEach { appendLine("  $it") }
                }
                if (mediaDiag.mpvLogs.isNotEmpty()) {
                    appendLine("MPV Native Logs (${mediaDiag.mpvLogs.size}):")
                    mediaDiag.mpvLogs.forEach { appendLine("  $it") }
                }
            }.trimEnd()
        )

        val sanitizedTdlibSection = LogSanitizer.sanitizeAll(
            buildString {
                appendLine("Auth State: ${mediaDiag.tdlibAuthState}")
                appendLine("Session ID: ${mediaDiag.tdlibSessionId}")
                appendLine("Session Mode: ${mediaDiag.tdlibSessionMode}")
                appendLine("Credentials Configured: ${mediaDiag.tdlibCredentialsConfigured}")
                appendLine("Native TDLib Loaded: ${mediaDiag.tdlibNativeLoaded}")
                appendLine("Cached Files: ${mediaDiag.tdlibCachedFilesCount} | Resolved Chats: ${mediaDiag.tdlibResolvedChatsCount} | Active Leases: ${mediaDiag.tdlibActiveLeasesCount}")
                appendLine("Streaming Status: ${mediaDiag.tdlibStreamingStatus}")
                if (mediaDiag.tdlibLastError.isNotBlank()) {
                    appendLine("Last TDLib Error: ${mediaDiag.tdlibLastError}")
                }
                if (mediaDiag.tdlibEvents.isNotEmpty()) {
                    appendLine("Recent TDLib Events (${mediaDiag.tdlibEvents.size}):")
                    mediaDiag.tdlibEvents.forEach { appendLine("  $it") }
                }
            }.trimEnd()
        )

        val sanitizedPackSection = LogSanitizer.sanitizeAll(
            buildString {
                appendLine("Pack Engine Status: ${mediaDiag.packStatus}")
                if (mediaDiag.packLastError.isNotBlank()) {
                    appendLine("Last Pack Error: ${mediaDiag.packLastError}")
                }
                if (mediaDiag.packEvents.isNotEmpty()) {
                    appendLine("Recent Pack / Torrent / Zip Events (${mediaDiag.packEvents.size}):")
                    mediaDiag.packEvents.forEach { appendLine("  $it") }
                }
            }.trimEnd()
        )

        val sanitizedTimelineSection = LogSanitizer.sanitizeAll(
            if (appSnap.timelineEvents.isEmpty()) "(No in-memory timeline events yet)"
            else appSnap.timelineEvents.joinToString("\n")
        )

        val sanitizedLogcatBlock = if (logcatLines.isNotEmpty()) {
            LogSanitizer.sanitizeAll(logcatLines.joinToString("\n") { it.raw })
        } else {
            "(Logcat empty or not requested)"
        }

        return buildString {
            appendLine("=================================================================")
            appendLine("             KRYPTON PLAYER ADVANCED DUMP LOG                    ")
            appendLine("=================================================================")
            appendLine("Generated At: $timestamp")
            if (sanitizedSummary.isNotBlank()) {
                appendLine("Issue Summary: $sanitizedSummary")
            }
            appendLine()

            appendLine("----------------- DEVICE, MEMORY, NETWORK & PERMS ---------------")
            appendLine("App Name: ${specs.appName}")
            appendLine("Package: ${specs.packageName}")
            appendLine("Version: ${specs.versionName} (${specs.versionCode})")
            appendLine("Android OS: Android ${specs.androidVersion} (API ${specs.sdkInt})")
            appendLine("Device: ${specs.manufacturer} ${specs.model} (${specs.brand} / ${specs.device})")
            appendLine("Supported ABIs: ${specs.supportedAbis.joinToString(", ")}")
            appendLine("JVM Heap: ${specs.usedHeapMb}MB used / ${specs.maxHeapMb}MB max")
            appendLine("System RAM: ${specs.freeRamMb}MB free / ${specs.totalRamMb}MB total")
            appendLine("Free Internal Storage: ${specs.freeInternalStorageMb}MB")
            appendLine("Network: ${specs.networkSummary}")
            appendLine("Permissions: ${specs.mediaPermissionSummary}")
            appendLine()

            appendLine("----------- APP WINDOWS, ROUTES & OPEN DIALOGS ------------------")
            appendLine(sanitizedWindowSection)
            appendLine()

            appendLine("----------- API & NETWORK REQUEST / ERROR LOGS ------------------")
            appendLine(sanitizedApiSection)
            appendLine()

            appendLine("----------- CAPTURED APP ERRORS & WARNINGS ----------------------")
            appendLine(sanitizedErrorsSection)
            appendLine()

            if (crashSummary.isNotBlank()) {
                appendLine("----------- LATEST PERSISTED CRASH / ANR REPORT -----------------")
                appendLine(crashSummary)
                appendLine()
            }

            appendLine("----------- MPV PLAYER, VIDEO/AUDIO & SURFACE DIAGNOSTICS -------")
            appendLine(sanitizedMediaSection)
            appendLine()

            appendLine("------------- TDLIB / TELEGRAM SESSION DIAGNOSTICS --------------")
            appendLine(sanitizedTdlibSection)
            appendLine()

            appendLine("------------- TORRENT, ZIP & PAYLOAD ROUTER ---------------------")
            appendLine(sanitizedPackSection)
            appendLine()

            appendLine("------------- APP ACTIVITY & USER BREADCRUMBS -------------------")
            appendLine(sanitizedBreadcrumbs)
            appendLine()

            appendLine("------------- UNIFIED APP RUNTIME TIMELINE ----------------------")
            appendLine(sanitizedTimelineSection)
            appendLine()

            if (persistentJournal.isNotBlank()) {
                appendLine("------------- PERSISTENT CROSS-SESSION JOURNAL ------------------")
                appendLine(persistentJournal)
                appendLine()
            }

            appendLine("------------------- SANITIZED SYSTEM LOGCAT ---------------------")
            appendLine(sanitizedLogcatBlock)
            appendLine("====================== END OF DUMP LOG ==========================")
        }
    }
}
