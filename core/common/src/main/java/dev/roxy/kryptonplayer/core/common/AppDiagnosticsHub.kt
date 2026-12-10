package dev.roxy.kryptonplayer.core.common

import android.content.Context
import android.os.Process
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class WindowRecord(
    val activityName: String,
    val processName: String = "",
    val lifecycleState: String = "Unknown",
    val hasFocus: Boolean = false,
    val inMultiWindow: Boolean = false,
    val inPictureInPicture: Boolean = false,
    val windowSize: String = "",
    val updatedAtMs: Long = System.currentTimeMillis(),
)

data class OverlayRecord(
    val name: String,
    val screen: String = "",
    val details: String = "",
    val openedAtMs: Long = System.currentTimeMillis(),
)

data class ApiDiagnosticsSnapshot(
    val totalRequests: Long = 0L,
    val successCount: Long = 0L,
    val httpErrorCount: Long = 0L,
    val networkErrorCount: Long = 0L,
    val failoverCount: Long = 0L,
    val lastFailedSummary: String = "",
    val recentErrors: List<String> = emptyList(),
    val recentRequests: List<String> = emptyList(),
)

data class AppDiagnosticsSnapshot(
    val processName: String = "",
    val pid: Int = 0,
    val appStartTimeMs: Long = 0L,
    val activeActivity: String = "Unknown",
    val activeRoute: String = "Unknown",
    val activeWindowSize: String = "",
    val isInPictureInPicture: Boolean = false,
    val isInMultiWindow: Boolean = false,
    val activeWindows: List<WindowRecord> = emptyList(),
    val openOverlays: List<OverlayRecord> = emptyList(),
    val windowEvents: List<String> = emptyList(),
    val capturedErrors: List<String> = emptyList(),
    val timelineEvents: List<String> = emptyList(),
    val apiStats: ApiDiagnosticsSnapshot = ApiDiagnosticsSnapshot(),
    val lastTrimMemoryLevel: String = "None",
)

/**
 * Cross-module, thread-safe telemetry aggregator with bounded in-memory ring buffers and
 * a persistent rotating session journal so events, window transitions, API failures, and
 * non-fatal errors across every screen and window survive into Dump Logs.
 */
object AppDiagnosticsHub {

    private const val DIAGNOSTICS_DIR = "diagnostics"
    private const val CURRENT_JOURNAL_FILE = "session_current.log"
    private const val PREVIOUS_JOURNAL_FILE = "session_previous.log"
    private const val MAX_JOURNAL_BYTES = 380L * 1024L

    private const val MAX_WINDOW_EVENTS = 160
    private const val MAX_ERROR_EVENTS = 250
    private const val MAX_TIMELINE_EVENTS = 450
    private const val MAX_API_EVENTS = 220
    private const val MAX_API_ERRORS = 150

    private val initialized = AtomicBoolean(false)
    private val appStartTimeMs = System.currentTimeMillis()
    private val timeFormatter = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var currentProcessName: String = ""

    @Volatile
    private var sanitizer: (String) -> String = { it }

    @Volatile
    private var activeActivity: String = "Unknown"

    @Volatile
    private var activeRoute: String = "Unknown"

    @Volatile
    private var activeWindowSize: String = ""

    @Volatile
    private var inPiP: Boolean = false

    @Volatile
    private var inMultiWindow: Boolean = false

    @Volatile
    private var lastTrimMemoryLevel: String = "None"

    @Volatile
    private var lastFailedApiSummary: String = ""

    private val windowMap = ConcurrentHashMap<String, WindowRecord>()
    private val overlayMap = ConcurrentHashMap<String, OverlayRecord>()

    private val windowEventQueue = ConcurrentLinkedQueue<String>()
    private val errorQueue = ConcurrentLinkedQueue<String>()
    private val timelineQueue = ConcurrentLinkedQueue<String>()
    private val apiEventQueue = ConcurrentLinkedQueue<String>()
    private val apiErrorQueue = ConcurrentLinkedQueue<String>()

    private val totalApiRequests = AtomicLong(0L)
    private val successApiRequests = AtomicLong(0L)
    private val httpErrorRequests = AtomicLong(0L)
    private val networkErrorRequests = AtomicLong(0L)
    private val failoverRequests = AtomicLong(0L)

    private val journalLock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "KryptonDiagJournal").apply { isDaemon = true }
    }

    fun init(
        context: Context,
        processName: String = "",
        sanitizer: ((String) -> String)? = null,
    ) {
        appContext = context.applicationContext
        if (processName.isNotBlank()) {
            currentProcessName = processName
        }
        if (sanitizer != null) {
            this.sanitizer = sanitizer
        }
        if (!initialized.compareAndSet(false, true)) return

        val isCrashSubprocess = currentProcessName.endsWith(":crash")
        ioExecutor.execute {
            runCatching {
                val dir = File(appContext!!.filesDir, DIAGNOSTICS_DIR).apply { mkdirs() }
                val current = File(dir, CURRENT_JOURNAL_FILE)
                val previous = File(dir, PREVIOUS_JOURNAL_FILE)
                synchronized(journalLock) {
                    if (!isCrashSubprocess && current.exists() && current.length() > 0L) {
                        if (previous.exists()) previous.delete()
                        current.copyTo(previous, overwrite = true)
                        current.writeText("", Charsets.UTF_8)
                    }
                }
                appendToJournal("SYS", "App", "Session started pid=${safePid()} proc=${currentProcessName.ifBlank { context.packageName }}")
            }
        }
    }

    fun setSanitizer(fn: (String) -> String) {
        sanitizer = fn
    }

    fun recordWindowLifecycle(
        activityName: String,
        lifecycleState: String,
        processName: String = currentProcessName,
        windowSize: String = "",
        multiWindow: Boolean = false,
        pip: Boolean = false,
    ) {
        val cleanName = clean(activityName)
        val prev = windowMap[cleanName]
        val resolvedSize = windowSize.ifBlank { prev?.windowSize.orEmpty() }
        val resolvedFocus = when (lifecycleState) {
            "Resumed", "Started" -> prev?.hasFocus ?: (lifecycleState == "Resumed")
            "Paused", "Stopped", "Destroyed" -> false
            else -> prev?.hasFocus ?: false
        }
        if (lifecycleState == "Destroyed") {
            windowMap.remove(cleanName)
        } else {
            windowMap[cleanName] = WindowRecord(
                activityName = cleanName,
                processName = processName.ifBlank { currentProcessName },
                lifecycleState = lifecycleState,
                hasFocus = resolvedFocus,
                inMultiWindow = multiWindow,
                inPictureInPicture = pip,
                windowSize = resolvedSize,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        if (lifecycleState == "Resumed" || lifecycleState == "Created") {
            activeActivity = cleanName
            if (resolvedSize.isNotBlank()) activeWindowSize = resolvedSize
            inMultiWindow = multiWindow
            inPiP = pip
        }
        val details = buildString {
            append("$lifecycleState: $cleanName")
            if (resolvedSize.isNotBlank()) append(" [$resolvedSize]")
            if (pip) append(" [PiP]")
            if (multiWindow) append(" [MultiWindow]")
        }
        pushBounded(windowEventQueue, "[${nowTime()}] [WINDOW] $details", MAX_WINDOW_EVENTS)
        recordEvent("WINDOW", cleanName, details)
    }

    fun recordWindowFocus(
        activityName: String,
        hasFocus: Boolean,
        windowSize: String = "",
        multiWindow: Boolean = false,
        pip: Boolean = false,
    ) {
        val cleanName = clean(activityName)
        val prev = windowMap[cleanName]
        val resolvedSize = windowSize.ifBlank { prev?.windowSize.orEmpty() }
        windowMap[cleanName] = WindowRecord(
            activityName = cleanName,
            processName = prev?.processName ?: currentProcessName,
            lifecycleState = prev?.lifecycleState ?: if (hasFocus) "Focused" else "Unfocused",
            hasFocus = hasFocus,
            inMultiWindow = multiWindow,
            inPictureInPicture = pip,
            windowSize = resolvedSize,
            updatedAtMs = System.currentTimeMillis(),
        )
        if (hasFocus) {
            activeActivity = cleanName
            if (resolvedSize.isNotBlank()) activeWindowSize = resolvedSize
            inMultiWindow = multiWindow
            inPiP = pip
        }
        val msg = "${if (hasFocus) "FocusGained" else "FocusLost"}: $cleanName" +
            (if (resolvedSize.isNotBlank()) " [$resolvedSize]" else "") +
            (if (pip) " [PiP]" else "") +
            (if (multiWindow) " [MultiWindow]" else "")
        pushBounded(windowEventQueue, "[${nowTime()}] [FOCUS] $msg", MAX_WINDOW_EVENTS)
        recordEvent("WINDOW", cleanName, msg)
    }

    fun recordWindowModeChange(
        activityName: String,
        inPictureInPicture: Boolean? = null,
        inMultiWindowMode: Boolean? = null,
        reason: String = "",
    ) {
        val cleanName = clean(activityName)
        if (inPictureInPicture != null) inPiP = inPictureInPicture
        if (inMultiWindowMode != null) inMultiWindow = inMultiWindowMode
        val prev = windowMap[cleanName]
        if (prev != null) {
            windowMap[cleanName] = prev.copy(
                inPictureInPicture = inPictureInPicture ?: prev.inPictureInPicture,
                inMultiWindow = inMultiWindowMode ?: prev.inMultiWindow,
                updatedAtMs = System.currentTimeMillis(),
            )
        }
        val msg = "ModeChange ($cleanName): PiP=${inPiP}, MultiWindow=$inMultiWindow" +
            if (reason.isNotBlank()) " ($reason)" else ""
        pushBounded(windowEventQueue, "[${nowTime()}] [WINDOW] $msg", MAX_WINDOW_EVENTS)
        recordEvent("WINDOW", cleanName, msg)
    }

    fun recordNav(route: String) {
        val cleanRoute = clean(route).ifBlank { return }
        activeRoute = cleanRoute
        pushBounded(windowEventQueue, "[${nowTime()}] [NAV] Route=$cleanRoute (Activity=$activeActivity)", MAX_WINDOW_EVENTS)
        recordEvent("NAV", activeActivity, "Route=$cleanRoute")
    }

    fun recordOverlay(name: String, isOpen: Boolean, screen: String = "", details: String = "") {
        val cleanName = clean(name).ifBlank { return }
        val cleanScreen = clean(screen)
        val cleanDetails = clean(details)
        if (isOpen) {
            overlayMap[cleanName] = OverlayRecord(
                name = cleanName,
                screen = cleanScreen,
                details = cleanDetails,
                openedAtMs = System.currentTimeMillis(),
            )
        } else {
            overlayMap.remove(cleanName)
        }
        val stateWord = if (isOpen) "Opened" else "Closed"
        val msg = buildString {
            append("$stateWord Overlay: $cleanName")
            if (cleanScreen.isNotBlank()) append(" on $cleanScreen")
            if (cleanDetails.isNotBlank()) append(" ($cleanDetails)")
        }
        pushBounded(windowEventQueue, "[${nowTime()}] [OVERLAY] $msg", MAX_WINDOW_EVENTS)
        recordEvent("OVERLAY", cleanName, msg)
    }

    fun recordTrimMemory(level: Int, levelLabel: String) {
        lastTrimMemoryLevel = "$levelLabel ($level) at ${nowTime()}"
        recordEvent("SYS", "Memory", "onTrimMemory: $levelLabel ($level)")
    }

    fun recordApiCall(
        method: String,
        url: String,
        statusCode: Int,
        durationMs: Long,
        bytesCount: Long = -1L,
        errorMessage: String? = null,
        responseSnippet: String? = null,
        isFailover: Boolean = false,
    ) {
        totalApiRequests.incrementAndGet()
        if (isFailover) {
            failoverRequests.incrementAndGet()
        }
        val safeUrl = clean(url)
        val ts = nowTime()
        val sizePart = if (bytesCount >= 0L) " ${bytesCount}B" else ""
        val failoverTag = if (isFailover) " [FAILOVER]" else ""

        if (statusCode in 200..299 && errorMessage.isNullOrBlank()) {
            successApiRequests.incrementAndGet()
            val entry = "[$ts] $method $safeUrl -> $statusCode (${durationMs}ms$sizePart)$failoverTag"
            pushBounded(apiEventQueue, entry, MAX_API_EVENTS)
            // Keep general timeline focused; slow or failover calls are also echoed to timeline
            if (isFailover || durationMs >= 2500L) {
                recordEvent("API", "HTTP", entry)
            }
            return
        }

        if (statusCode > 0) {
            httpErrorRequests.incrementAndGet()
        } else {
            networkErrorRequests.incrementAndGet()
        }

        val cleanErr = clean(errorMessage.orEmpty())
        val cleanSnippet = clean(responseSnippet.orEmpty())
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
            .take(260)

        val statusLabel = if (statusCode > 0) "HTTP $statusCode" else "NETWORK_ERR"
        val errorEntry = buildString {
            append("[$ts] $method $safeUrl -> $statusLabel (${durationMs}ms$sizePart)$failoverTag")
            if (cleanErr.isNotBlank()) append(" | err=$cleanErr")
            if (cleanSnippet.isNotBlank()) append(" | body=$cleanSnippet")
        }
        lastFailedApiSummary = errorEntry
        pushBounded(apiEventQueue, errorEntry, MAX_API_EVENTS)
        pushBounded(apiErrorQueue, errorEntry, MAX_API_ERRORS)
        recordError("API", errorEntry, null, category = "API_ERROR")
    }

    fun recordError(
        tag: String,
        message: String,
        throwable: Throwable? = null,
        category: String = "ERROR",
    ) {
        val cleanTag = clean(tag).ifBlank { "App" }
        val cleanMsg = clean(message).replace("\r", " ").replace("\n", " ").trim()
        val causeSummary = throwable?.let { formatThrowableCompact(it) }.orEmpty()
        val combined = buildString {
            append("[${nowTime()}] [$category/$cleanTag] ")
            if (cleanMsg.isNotBlank()) append(cleanMsg)
            if (causeSummary.isNotBlank()) {
                if (cleanMsg.isNotBlank()) append(" | ")
                append(causeSummary)
            }
        }
        pushBounded(errorQueue, combined, MAX_ERROR_EVENTS)
        pushBounded(timelineQueue, combined, MAX_TIMELINE_EVENTS)
        enqueueJournalLine(combined)
    }

    fun recordWarning(tag: String, message: String, category: String = "WARN") {
        val cleanTag = clean(tag).ifBlank { "App" }
        val cleanMsg = clean(message).replace("\r", " ").replace("\n", " ").trim()
        if (cleanMsg.isBlank()) return
        val entry = "[${nowTime()}] [$category/$cleanTag] $cleanMsg"
        pushBounded(errorQueue, entry, MAX_ERROR_EVENTS)
        pushBounded(timelineQueue, entry, MAX_TIMELINE_EVENTS)
        enqueueJournalLine(entry)
    }

    fun recordEvent(category: String, tag: String, message: String) {
        val cleanTag = clean(tag).ifBlank { "App" }
        val cleanMsg = clean(message).replace("\r", " ").replace("\n", " ").trim()
        if (cleanMsg.isBlank()) return
        val entry = "[${nowTime()}] [$category/$cleanTag] $cleanMsg"
        pushBounded(timelineQueue, entry, MAX_TIMELINE_EVENTS)
        enqueueJournalLine(entry)
    }

    fun recordFatalSync(threadName: String, throwable: Throwable) {
        val cleanTrace = clean(throwable.stackTraceToString().take(3500))
        val entry = "[${nowTime()}] [FATAL/Uncaught][$threadName] ${formatThrowableCompact(throwable)}\n$cleanTrace"
        pushBounded(errorQueue, "[${nowTime()}] [FATAL/$threadName] ${formatThrowableCompact(throwable)}", MAX_ERROR_EVENTS)
        pushBounded(timelineQueue, "[${nowTime()}] [FATAL/$threadName] ${formatThrowableCompact(throwable)}", MAX_TIMELINE_EVENTS)
        appendToJournalRaw(entry)
    }

    fun readPersistentJournal(context: Context? = null, maxChars: Int = 45_000): String {
        val ctx = context?.applicationContext ?: appContext ?: return ""
        return runCatching {
            val dir = File(ctx.filesDir, DIAGNOSTICS_DIR)
            if (!dir.exists()) return@runCatching ""
            val prevFile = File(dir, PREVIOUS_JOURNAL_FILE)
            val currFile = File(dir, CURRENT_JOURNAL_FILE)
            synchronized(journalLock) {
                buildString {
                    if (prevFile.exists() && prevFile.length() > 0L) {
                        val prevText = prevFile.readText(Charsets.UTF_8).takeLast(maxChars / 3)
                        if (prevText.isNotBlank()) {
                            appendLine("--- Previous Session Journal ---")
                            appendLine(clean(prevText).trimEnd())
                            appendLine()
                        }
                    }
                    if (currFile.exists() && currFile.length() > 0L) {
                        val remaining = (maxChars - length).coerceAtLeast(8_000)
                        val currText = currFile.readText(Charsets.UTF_8).takeLast(remaining)
                        if (currText.isNotBlank()) {
                            appendLine("--- Current Session Journal ---")
                            append(clean(currText).trimEnd())
                        }
                    }
                }.trim()
            }
        }.getOrDefault("")
    }

    fun getSnapshot(): AppDiagnosticsSnapshot {
        return AppDiagnosticsSnapshot(
            processName = currentProcessName,
            pid = safePid(),
            appStartTimeMs = appStartTimeMs,
            activeActivity = activeActivity,
            activeRoute = activeRoute,
            activeWindowSize = activeWindowSize,
            isInPictureInPicture = inPiP,
            isInMultiWindow = inMultiWindow,
            activeWindows = windowMap.values.sortedByDescending { it.updatedAtMs },
            openOverlays = overlayMap.values.sortedByDescending { it.openedAtMs },
            windowEvents = windowEventQueue.toList(),
            capturedErrors = errorQueue.toList(),
            timelineEvents = timelineQueue.toList(),
            apiStats = ApiDiagnosticsSnapshot(
                totalRequests = totalApiRequests.get(),
                successCount = successApiRequests.get(),
                httpErrorCount = httpErrorRequests.get(),
                networkErrorCount = networkErrorRequests.get(),
                failoverCount = failoverRequests.get(),
                lastFailedSummary = lastFailedApiSummary,
                recentErrors = apiErrorQueue.toList(),
                recentRequests = apiEventQueue.toList(),
            ),
            lastTrimMemoryLevel = lastTrimMemoryLevel,
        )
    }

    private fun enqueueJournalLine(line: String) {
        if (appContext == null) return
        ioExecutor.execute {
            appendToJournalRaw(line)
        }
    }

    private fun appendToJournal(category: String, tag: String, message: String) {
        appendToJournalRaw("[${nowTime()}] [$category/$tag] ${clean(message)}")
    }

    private fun appendToJournalRaw(line: String) {
        val ctx = appContext ?: return
        runCatching {
            val dir = File(ctx.filesDir, DIAGNOSTICS_DIR).apply { mkdirs() }
            val current = File(dir, CURRENT_JOURNAL_FILE)
            val previous = File(dir, PREVIOUS_JOURNAL_FILE)
            synchronized(journalLock) {
                if (current.exists() && current.length() > MAX_JOURNAL_BYTES) {
                    if (previous.exists()) previous.delete()
                    current.copyTo(previous, overwrite = true)
                    current.writeText("", Charsets.UTF_8)
                }
                current.appendText(line + "\n", Charsets.UTF_8)
            }
        }
    }

    private fun formatThrowableCompact(t: Throwable): String {
        val msg = clean(t.message.orEmpty())
        val cause = t.cause?.let { "${it.javaClass.simpleName}: ${clean(it.message.orEmpty())}" }
        val appFrame = t.stackTrace.firstOrNull {
            it.className.startsWith("dev.roxy.kryptonplayer")
        } ?: t.stackTrace.firstOrNull()
        val loc = appFrame?.let { "${it.fileName ?: it.className.substringAfterLast('.')}:${it.lineNumber}" }
        return buildString {
            append(t.javaClass.simpleName)
            if (msg.isNotBlank()) append(": $msg")
            if (!cause.isNullOrBlank()) append(" [cause=$cause]")
            if (!loc.isNullOrBlank()) append(" @ $loc")
        }
    }

    private fun clean(text: String): String = runCatching { sanitizer(text) }.getOrDefault(text)

    private fun safePid(): Int = runCatching { Process.myPid() }.getOrDefault(0)

    private fun nowTime(): String = timeFormatter.get()?.format(Date()) ?: ""

    private fun <T> pushBounded(queue: ConcurrentLinkedQueue<T>, item: T, max: Int) {
        queue.offer(item)
        while (queue.size > max) {
            queue.poll()
        }
    }
}
