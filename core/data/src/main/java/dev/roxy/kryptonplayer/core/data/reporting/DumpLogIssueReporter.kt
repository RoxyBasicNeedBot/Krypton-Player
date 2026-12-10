package dev.roxy.kryptonplayer.core.data.reporting

import android.content.Context
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsHub
import dev.roxy.kryptonplayer.core.common.AppDiagnosticsSnapshot
import dev.roxy.kryptonplayer.core.common.CrashBreadcrumbs
import dev.roxy.kryptonplayer.core.data.network.NetworkConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DumpLogBundle(
    val specs: DeviceSpecs,
    val logLineCount: Int,
    val sanitizedLogcat: String,
    val markdownReport: String,
    val fullPlainTextDump: String,
    val logEntries: List<LogcatEntry> = emptyList(),
    val diagnostics: MediaDiagnosticInfo = MediaDiagnosticsTracker.getDiagnostics(),
    val appSnapshot: AppDiagnosticsSnapshot = AppDiagnosticsHub.getSnapshot(),
)

sealed interface DumpLogSubmitResult {
    data class IssueCreated(
        val issueNumber: Int,
        val issueUrl: String,
        val markdownReport: String,
    ) : DumpLogSubmitResult

    data class FallbackReady(
        val reason: String,
        val markdownReport: String,
        val fullPlainTextDump: String,
        val prefilledIssueUrl: String,
    ) : DumpLogSubmitResult
}

/**
 * Collects sanitized diagnostic dump logs across MPV, TDLib, Activity lifecycle,
 * and system logcat; submits GitHub issues via relay or opens a rich pre-filled
 * GitHub new-issue URL; and exports complete untruncated `.txt` files for sharing.
 */
object DumpLogIssueReporter {

    private const val DUMP_LOG_RELAY_URL = "https://agni-core.agni-dev-core.workers.dev/issues/dump-log"
    private const val GITHUB_NEW_ISSUE_URL = "https://github.com/RoxyBasicNeedBot/Krypton-Player/issues/new"
    private const val CLIENT_HEADER_VALUE = "krypton-player-android"
    private const val LOGCAT_PREVIEW_LIMIT = 2500
    private const val MAX_TITLE_CHARS = 180
    private const val MAX_PREFILLED_URL_CHARS = 7800
    private const val MAX_CACHED_EXPORT_FILES = 5
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(dev.roxy.kryptonplayer.core.data.network.ApiDiagnosticInterceptor("IssueRelay"))
            .build()
    }

    suspend fun collectPreview(
        context: Context,
        category: String = "Bug Report",
        description: String = "",
    ): DumpLogBundle = withContext(Dispatchers.IO) {
        AppDiagnosticsHub.init(context, sanitizer = LogSanitizer::sanitize)
        val specs = AppLogCollector.collectDeviceSpecs(context)
        val diag = MediaDiagnosticsTracker.getDiagnostics()
        val appSnap = AppDiagnosticsHub.getSnapshot()
        val logEntries = LogcatDumper.dumpLogcat(limit = LOGCAT_PREVIEW_LIMIT)
        val sanitizedLogcat = LogSanitizer.sanitizeAll(
            logEntries.joinToString("\n") { it.raw }
        ).trim()

        val markdownReport = AppLogCollector.generateGitHubIssueMarkdown(
            context = context,
            issueCategory = category,
            userDescription = description,
            fullLogcatText = sanitizedLogcat,
        )

        val fullPlainTextDump = AppLogCollector.generateFullPlainTextDump(
            context = context,
            issueSummary = description,
            logcatLines = logEntries,
        )

        DumpLogBundle(
            specs = specs,
            logLineCount = logEntries.size,
            sanitizedLogcat = sanitizedLogcat,
            markdownReport = markdownReport,
            fullPlainTextDump = fullPlainTextDump,
            logEntries = logEntries,
            diagnostics = diag,
            appSnapshot = appSnap,
        )
    }

    suspend fun exportDumpFile(
        context: Context,
        fullPlainTextDump: String,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "dump_logs").apply { mkdirs() }
        dir.listFiles()
            ?.sortedByDescending { it.lastModified() }
            ?.drop(MAX_CACHED_EXPORT_FILES - 1)
            ?.forEach { oldFile -> runCatching { oldFile.delete() } }

        val timestamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "krypton-dump-$timestamp.txt")
        outFile.writeText(fullPlainTextDump, Charsets.UTF_8)
        outFile
    }

    suspend fun submitDumpLogIssue(
        context: Context,
        title: String,
        category: String,
        description: String,
    ): DumpLogSubmitResult = withContext(Dispatchers.IO) {
        val cleanCategory = LogSanitizer.sanitize(category)
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .ifBlank { "Bug Report" }

        val cleanDescription = LogSanitizer.sanitizeAll(description).trim()

        val cleanTitle = LogSanitizer.sanitize(title)
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .ifBlank { "[$cleanCategory] Krypton Player Bug Report" }
            .take(MAX_TITLE_CHARS)

        val bundle = collectPreview(
            context = context,
            category = cleanCategory,
            description = cleanDescription,
        )

        val prefilledUrl = buildPrefilledIssueUrl(
            title = cleanTitle,
            category = cleanCategory,
            description = cleanDescription,
            specs = bundle.specs,
            logEntries = bundle.logEntries,
            diag = bundle.diagnostics,
            appSnapshot = bundle.appSnapshot,
            fullReportChars = bundle.markdownReport.length,
        )

        val payloadJson = JSONObject().apply {
            put("title", cleanTitle)
            put("category", cleanCategory)
            put("description", cleanDescription)
            put("body", bundle.markdownReport)
            put("appVersion", "${bundle.specs.versionName} (${bundle.specs.versionCode})")
            put("deviceModel", "${bundle.specs.manufacturer} ${bundle.specs.model}".trim())
            put("androidVersion", "Android ${bundle.specs.androidVersion} (API ${bundle.specs.sdkInt})")
            put("abi", bundle.specs.supportedAbis.joinToString(", ").ifBlank { "unknown" })
        }.toString()

        val safeVersionForHeader = bundle.specs.versionName
            .replace(Regex("[^\\x20-\\x7E]"), "")
            .ifBlank { "1.0.0" }

        val configuredWorkerBase = NetworkConfig.BASE_URL
            .trim()
            .takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?.takeIf { it.trimEnd('/') != NetworkConfig.PRIMARY_GATEWAY_URL.trimEnd('/') }

        val relayUrls = buildList {
            if (configuredWorkerBase != null) {
                add(configuredWorkerBase.trimEnd('/') + "/issues/dump-log")
            }
            add(DUMP_LOG_RELAY_URL)
        }

        var preferredFailureReason: String? = null
        var hadNon404PrimaryFailure = false

        try {
            for ((index, targetUrl) in relayUrls.withIndex()) {
                val requestBuilder = Request.Builder()
                    .url(targetUrl)
                    .header("Content-Type", "application/json")
                    .header("X-Agni-Client", CLIENT_HEADER_VALUE)
                    .header("User-Agent", "KryptonPlayer-Android/$safeVersionForHeader")

                if (configuredWorkerBase != null && index == 0 && NetworkConfig.CLIENT_KEY.isNotBlank()) {
                    requestBuilder.header("X-Arch-Client-Key", NetworkConfig.CLIENT_KEY)
                }

                val request = requestBuilder
                    .post(payloadJson.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                try {
                    httpClient.newCall(request).execute().use { response ->
                        val rawBody = response.body?.string().orEmpty()
                        val json = parseJsonOrNull(rawBody)

                        val okFlag = json?.optBoolean("ok", true) ?: false
                        val issueNumber = json?.optInt("issueNumber", 0) ?: 0
                        val issueUrl = json?.optString("issueUrl", "").orEmpty()

                        if (response.isSuccessful && okFlag && issueNumber > 0 && issueUrl.isNotBlank()) {
                            return@withContext DumpLogSubmitResult.IssueCreated(
                                issueNumber = issueNumber,
                                issueUrl = issueUrl,
                                markdownReport = bundle.markdownReport,
                            )
                        }

                        val errorCode = json?.optString("code", "").orEmpty()
                        val errorMessage = json?.optString("error", "").orEmpty()
                        val reason = mapHttpFailureReason(
                            statusCode = response.code,
                            errorCode = errorCode,
                            errorMessage = errorMessage,
                        )
                        if (index == 0 && response.code != 404) {
                            hadNon404PrimaryFailure = true
                            preferredFailureReason = reason
                        } else if (!hadNon404PrimaryFailure) {
                            preferredFailureReason = reason
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (index == relayUrls.lastIndex) throw e
                    if (!hadNon404PrimaryFailure) {
                        preferredFailureReason = e.message
                    }
                }
            }

            DumpLogSubmitResult.FallbackReady(
                reason = preferredFailureReason ?: "Unable to submit issue automatically.",
                markdownReport = bundle.markdownReport,
                fullPlainTextDump = bundle.fullPlainTextDump,
                prefilledIssueUrl = prefilledUrl,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            DumpLogSubmitResult.FallbackReady(
                reason = "Network unreachable (${e.message ?: e.javaClass.simpleName}). Pre-filled issue ready & full dump copied.",
                markdownReport = bundle.markdownReport,
                fullPlainTextDump = bundle.fullPlainTextDump,
                prefilledIssueUrl = prefilledUrl,
            )
        } catch (e: Exception) {
            DumpLogSubmitResult.FallbackReady(
                reason = "Unable to reach issue relay (${e.message ?: e.javaClass.simpleName}). Pre-filled issue ready & full dump copied.",
                markdownReport = bundle.markdownReport,
                fullPlainTextDump = bundle.fullPlainTextDump,
                prefilledIssueUrl = prefilledUrl,
            )
        }
    }

    private fun parseJsonOrNull(raw: String): JSONObject? {
        if (raw.isBlank()) return null
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun mapHttpFailureReason(
        statusCode: Int,
        errorCode: String,
        errorMessage: String,
    ): String {
        return when {
            statusCode == 404 ->
                "Direct relay unavailable (HTTP 404). Pre-filled GitHub issue opened & full report copied to clipboard (or share .txt)."
            statusCode == 503 || errorCode == "TOKEN_UNCONFIGURED" ->
                "Direct issue relay token is unconfigured. Opening pre-filled GitHub issue with full dump copied."
            statusCode == 413 ->
                "Dump log exceeded relay limit (HTTP 413). Opening pre-filled GitHub issue with full dump copied."
            statusCode == 429 ->
                "Issue relay rate limit reached. Opening pre-filled GitHub issue with full dump copied."
            statusCode == 401 || statusCode == 403 ->
                errorMessage.ifBlank { "Issue relay rejected request (HTTP $statusCode)" }
            errorMessage.isNotBlank() ->
                "Issue relay returned HTTP $statusCode: $errorMessage"
            else ->
                "Issue relay returned HTTP $statusCode"
        }
    }

    private fun buildPrefilledIssueUrl(
        title: String,
        category: String,
        description: String,
        specs: DeviceSpecs,
        logEntries: List<LogcatEntry>,
        diag: MediaDiagnosticInfo,
        appSnapshot: AppDiagnosticsSnapshot,
        fullReportChars: Int,
    ): String {
        val sanitizedDiagnostics = LogSanitizer.sanitizeAll(
            MediaDiagnosticsTracker.formatDiagnosticsMarkdown(maxEvents = 12)
        ).trim()
        val sanitizedBreadcrumbs = LogSanitizer.sanitizeAll(
            CrashBreadcrumbs.dump()
        ).trim()
        val sanitizedApiErrors = LogSanitizer.sanitizeAll(
            appSnapshot.apiStats.recentErrors.takeLast(8).joinToString("\n")
        ).trim()
        val sanitizedCapturedErrors = LogSanitizer.sanitizeAll(
            appSnapshot.capturedErrors.takeLast(10).joinToString("\n")
        ).trim()

        val primaryKeyLogs = logEntries
            .filter { entry ->
                val raw = entry.raw
                val isAppTag = entry.tag.contains("Tdlib", ignoreCase = true) ||
                    entry.tag.contains("Telegram", ignoreCase = true) ||
                    entry.tag.contains("SmartTelegram", ignoreCase = true) ||
                    entry.tag.contains("Torrent", ignoreCase = true) ||
                    entry.tag.contains("SafeZip", ignoreCase = true) ||
                    entry.tag.contains("Network", ignoreCase = true) ||
                    entry.tag.contains("Api", ignoreCase = true) ||
                    entry.tag.contains("Coil", ignoreCase = true) ||
                    entry.tag.contains("ImageLoader", ignoreCase = true) ||
                    entry.tag.contains("LocalStorageMedia", ignoreCase = true) ||
                    entry.tag.contains("MPV", ignoreCase = true) ||
                    entry.tag.contains("Playback", ignoreCase = true) ||
                    entry.tag.contains("LocalMedia", ignoreCase = true) ||
                    entry.tag.contains("DumpLog", ignoreCase = true) ||
                    entry.tag.contains("AppLog", ignoreCase = true) ||
                    entry.tag.contains("OkHttp", ignoreCase = true) ||
                    entry.tag.contains("GlobalException", ignoreCase = true) ||
                    entry.tag.contains("AndroidRuntime", ignoreCase = true)
                val isFrameworkNoise = raw.contains("WindowOnBackDispatcher") ||
                    raw.contains("Unable to match the desired swap behavior") ||
                    raw.contains("Missing inline cache")
                isAppTag || (entry.level.ordinal >= LogLevel.WARN.ordinal && !isFrameworkNoise)
            }
        val selectedLogs = if (primaryKeyLogs.isNotEmpty()) {
            primaryKeyLogs
        } else {
            logEntries.filter { it.level.ordinal >= LogLevel.WARN.ordinal }
        }
        val keyLogLines = selectCompactKeyLogsWithHeaders(selectedLogs, maxLines = 28)
            .let { LogSanitizer.sanitizeAll(it).trim() }

        val fullKb = (fullReportChars / 1024).coerceAtLeast(1)
        val compactBody = buildString {
            appendLine("> Full ~${fullKb}KB sanitized dump was copied to your clipboard. Paste below or attach the exported `.txt` if more log lines are needed.")
            appendLine()
            appendLine("### Device, Window & API Summary")
            appendLine(AppLogCollector.formatDeviceSpecsMarkdown(specs))
            appendLine("- **Window / Route**: `${appSnapshot.activeActivity}` · `${appSnapshot.activeRoute}` (PiP=${appSnapshot.isInPictureInPicture})")
            val apiErrCount = appSnapshot.apiStats.httpErrorCount + appSnapshot.apiStats.networkErrorCount
            appendLine("- **API Stats**: ${appSnapshot.apiStats.totalRequests} requests · $apiErrCount errors")
            appendLine()
            appendLine("### Summary")
            appendLine("- **Category**: $category")
            if (description.isNotBlank()) {
                appendLine("- **Description**: ${description.take(650)}")
            } else {
                appendLine("- **Description**: Please describe what happened and steps to reproduce.")
            }
            if (sanitizedApiErrors.isNotBlank()) {
                appendLine()
                appendLine("### Recent API Failures")
                appendLine("```text")
                appendLine(trimTrailingCompleteLines(sanitizedApiErrors, 900))
                appendLine("```")
            }
            if (sanitizedCapturedErrors.isNotBlank()) {
                appendLine()
                appendLine("### Captured App Errors")
                appendLine("```text")
                appendLine(trimTrailingCompleteLines(sanitizedCapturedErrors, 900))
                appendLine("```")
            }
            appendLine()
            appendLine("### MPV & TDLib Engine Health")
            appendLine(sanitizedDiagnostics.take(1800))
            if (sanitizedBreadcrumbs.isNotBlank() && sanitizedBreadcrumbs != "No recent actions recorded.") {
                appendLine()
                appendLine("### Recent Activity & Breadcrumbs")
                appendLine("```text")
                appendLine(sanitizedBreadcrumbs.lines().takeLast(12).joinToString("\n").take(850))
                appendLine("```")
            }
            if (keyLogLines.isNotBlank()) {
                appendLine()
                appendLine("### Key Playback / Torrent / TDLib / Error Logs")
                appendLine("```text")
                appendLine(trimTrailingCompleteLines(keyLogLines, 1500))
                appendLine("```")
            }
            if (diag.mpvLogs.isNotEmpty()) {
                appendLine()
                appendLine("### Recent MPV Native Logs")
                appendLine("```text")
                appendLine(LogSanitizer.sanitizeAll(diag.mpvLogs.takeLast(8).joinToString("\n")).take(650))
                appendLine("```")
            }
        }.trim()

        val encodedTitle = urlEncode(title)
        val basePrefix = "$GITHUB_NEW_ISSUE_URL?title=$encodedTitle&body="
        if (basePrefix.length >= MAX_PREFILLED_URL_CHARS) {
            return "$GITHUB_NEW_ISSUE_URL?title=${urlEncode(title.take(100))}"
        }

        val fullCandidate = basePrefix + urlEncode(compactBody)
        if (fullCandidate.length <= MAX_PREFILLED_URL_CHARS) {
            return fullCandidate
        }

        val truncationNote = "\n...(compact summary truncated — paste full clipboard dump here)"
        var low = 0
        var high = compactBody.length
        var bestBody = ""

        while (low <= high) {
            val mid = (low + high) ushr 1
            val safeEnd = adjustForSurrogatePair(compactBody, mid)
            val lineSnapEnd = compactBody.lastIndexOf('\n', startIndex = (safeEnd - 1).coerceAtLeast(0))
                .takeIf { it > safeEnd / 2 } ?: safeEnd
            var snippet = compactBody.substring(0, lineSnapEnd).trimEnd()
            val openFenceCount = Regex("```").findAll(snippet).count()
            if (openFenceCount % 2 == 1) {
                snippet += "\n```"
            }
            val candidateBody = snippet + truncationNote
            val encodedCandidate = basePrefix + urlEncode(candidateBody)
            if (encodedCandidate.length <= MAX_PREFILLED_URL_CHARS) {
                bestBody = candidateBody
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        return if (bestBody.isNotEmpty()) {
            basePrefix + urlEncode(bestBody)
        } else {
            basePrefix.removeSuffix("&body=")
        }
    }

    private fun adjustForSurrogatePair(text: String, index: Int): Int {
        if (index <= 0 || index >= text.length) return index.coerceIn(0, text.length)
        return if (Character.isHighSurrogate(text[index - 1]) && Character.isLowSurrogate(text[index])) {
            index - 1
        } else {
            index
        }
    }

    private fun urlEncode(value: String): String {
        return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }

    /**
     * Picks the tail of relevant logcat lines while ensuring stack-trace headers (`Exception:` / `Caused by:`)
     * are not dropped when a trace exceeds [maxLines].
     */
    private fun selectCompactKeyLogsWithHeaders(
        entries: List<LogcatEntry>,
        maxLines: Int,
    ): String {
        if (entries.isEmpty()) return ""
        val tail = entries.takeLast(maxLines).toMutableList()
        val firstSelectedIdx = entries.size - tail.size
        // If the slice starts on indented `\tat` stack frames, prepend its exception header line(s)
        if (firstSelectedIdx > 0 && isStackFrameLine(tail.first())) {
            var idx = firstSelectedIdx - 1
            val headerPrepends = ArrayList<LogcatEntry>(4)
            while (idx >= 0 && headerPrepends.size < 4) {
                val candidate = entries[idx]
                headerPrepends.add(candidate)
                if (!isStackFrameLine(candidate) && candidate.message.isNotBlank()) {
                    break
                }
                idx--
            }
            tail.addAll(0, headerPrepends.asReversed())
        }
        return tail.joinToString("\n") { it.raw }
    }

    private fun isStackFrameLine(entry: LogcatEntry): Boolean {
        val msg = entry.message.trimStart()
        return msg.startsWith("at ") || entry.raw.contains("\tat ")
    }

    private fun trimTrailingCompleteLines(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val cut = text.takeLast(maxChars)
        val firstNewline = cut.indexOf('\n')
        return if (firstNewline in 1 until cut.length - 1) {
            "...\n" + cut.substring(firstNewline + 1)
        } else {
            cut
        }
    }
}
