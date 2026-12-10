package dev.roxy.kryptonplayer.core.data.reporting

import android.os.Build
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

enum class LogLevel(val priorityLetter: Char, val label: String) {
    VERBOSE('V', "Verbose"),
    DEBUG('D', "Debug"),
    INFO('I', "Info"),
    WARN('W', "Warning"),
    ERROR('E', "Error"),
    ASSERT('A', "Assert");

    companion object {
        fun fromChar(char: Char): LogLevel = when (char) {
            'V' -> VERBOSE
            'D' -> DEBUG
            'I' -> INFO
            'W' -> WARN
            'E' -> ERROR
            'A' -> ASSERT
            else -> DEBUG
        }
    }
}

data class LogcatEntry(
    val raw: String,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val timestamp: String,
)

/**
 * Utility to dump, parse, sanitize, and filter system, crash, and player runtime logs using `logcat -d`.
 */
object LogcatDumper {

    // Regex for standard logcat time format: "04-12 14:22:05.123 D/MyTag( 1234): message"
    private val LOGCAT_TIME_REGEX = Pattern.compile(
        """^([0-9]{2}-[0-9]{2}\s+[0-9]{2}:[0-9]{2}:[0-9]{2}\.[0-9]{3})\s+([VDIWEA])/([^(]+)(?:\(\s*([0-9]+)\))?:\s*(.*)$"""
    )

    private fun runLogcatCommand(vararg command: String): List<String> {
        return runCatching {
            val process = ProcessBuilder(*command).redirectErrorStream(true).start()
            val lines = BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
            runCatching { process.waitFor(2, TimeUnit.SECONDS) }
            runCatching { process.destroy() }
            lines
        }.getOrDefault(emptyList())
    }

    /**
     * Dumps and sanitizes recent system logcat messages across `main`, `system`, and `crash` buffers asynchronously.
     *
     * @param limit Maximum number of recent log lines to capture (default 2500).
     * @param minLevel Minimum log level priority to include.
     * @param tagFilter Optional tag filter substring.
     */
    suspend fun dumpLogcat(
        limit: Int = 2500,
        minLevel: LogLevel = LogLevel.VERBOSE,
        tagFilter: String? = null,
    ): List<LogcatEntry> = withContext(Dispatchers.IO) {
        val entries = mutableListOf<LogcatEntry>()
        try {
            val clampedLimit = limit.coerceIn(100, 4000)
            val pidFlag = "--pid=${Process.myPid()}"

            var rawLines = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                runLogcatCommand("logcat", "-d", "-v", "time", "-b", "main", "-b", "system", "-b", "crash", pidFlag)
            } else {
                emptyList()
            }
            if (rawLines.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                rawLines = runLogcatCommand("logcat", "-d", "-v", "time", pidFlag)
            }
            if (rawLines.isEmpty()) {
                rawLines = runLogcatCommand("logcat", "-d", "-v", "time", "-b", "main", "-b", "system", "-b", "crash")
            }
            if (rawLines.isEmpty()) {
                rawLines = runLogcatCommand("logcat", "-d", "-v", "time")
            }

            // Also grab recent crash buffer lines related to Krypton Player in case the app restarted after a crash
            val crashLines = runLogcatCommand("logcat", "-d", "-v", "time", "-b", "crash")
                .takeLast(300)
                .filter { line ->
                    line.contains("kryptonplayer", ignoreCase = true) ||
                        line.contains("archplayer", ignoreCase = true) ||
                        line.contains("FATAL EXCEPTION", ignoreCase = true) ||
                        line.contains("AndroidRuntime", ignoreCase = true) ||
                        line.startsWith("\tat ") ||
                        line.contains("Caused by:")
                }

            val mergedRaw = if (crashLines.isEmpty()) {
                rawLines
            } else {
                val existingSet = rawLines.toHashSet()
                val extraCrash = crashLines.filter { it !in existingSet }
                if (extraCrash.isEmpty()) rawLines else rawLines + listOf("--------- recent crash buffer ---------") + extraCrash
            }

            val tailLines = mergedRaw.takeLast(clampedLimit)
            var lastParsedLevel = LogLevel.DEBUG

            for (rawLine in tailLines) {
                val sanitized = LogSanitizer.sanitize(rawLine)
                val matcher = LOGCAT_TIME_REGEX.matcher(sanitized)

                val entry = if (matcher.matches()) {
                    val timestamp = matcher.group(1) ?: ""
                    val levelChar = matcher.group(2)?.firstOrNull() ?: 'D'
                    val tag = matcher.group(3)?.trim() ?: ""
                    val message = matcher.group(5) ?: ""
                    val level = LogLevel.fromChar(levelChar)
                    lastParsedLevel = level
                    LogcatEntry(sanitized, level, tag, message, timestamp)
                } else {
                    val trimmed = sanitized.trimStart()
                    val isContinuation = trimmed.startsWith("at ") ||
                        trimmed.startsWith("Caused by:") ||
                        trimmed.startsWith("...")
                    val inheritedLevel = if (isContinuation) lastParsedLevel else LogLevel.DEBUG
                    LogcatEntry(
                        raw = sanitized,
                        level = inheritedLevel,
                        tag = "System",
                        message = sanitized,
                        timestamp = "",
                    )
                }

                if (entry.level.ordinal >= minLevel.ordinal) {
                    if (tagFilter.isNullOrBlank() || entry.tag.contains(tagFilter, ignoreCase = true)) {
                        entries.add(entry)
                    }
                }
            }
        } catch (e: Exception) {
            entries.add(
                LogcatEntry(
                    raw = "Unable to dump system logcat: ${e.message}",
                    level = LogLevel.ERROR,
                    tag = "LogcatDumper",
                    message = "Unable to dump system logcat: ${e.message}",
                    timestamp = "",
                )
            )
        }
        entries
    }

    /**
     * Convenience method to return raw sanitized logcat as a single String.
     */
    suspend fun dumpLogcatString(limit: Int = 2500): String = withContext(Dispatchers.IO) {
        val list = dumpLogcat(limit = limit)
        list.joinToString("\n") { it.raw }
    }
}
