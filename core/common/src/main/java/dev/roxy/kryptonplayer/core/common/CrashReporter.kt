package dev.roxy.kryptonplayer.core.common

import kotlinx.coroutines.CancellationException

interface CrashReporterSink {
    fun log(message: String)
    fun setCustomKey(key: String, value: String)
    fun setCustomKey(key: String, value: Boolean)
    fun setCustomKey(key: String, value: Int)
    fun setCustomKey(key: String, value: Long)
    fun setUserId(userId: String)
    fun recordException(throwable: Throwable)
    fun sendUnsentReports()
}

/**
 * Lightweight, zero-dependency bridge in `core:common` forwarding breadcrumbs,
 * custom keys, and non-fatal exceptions from every module to Firebase Crashlytics.
 */
object CrashReporter {
    private const val MAX_LOG_LEN = 1024
    private const val MAX_KEY_VALUE_LEN = 1024

    @Volatile
    private var sink: CrashReporterSink? = null

    fun install(sink: CrashReporterSink) {
        this.sink = sink
    }

    fun log(message: String) {
        if (message.isBlank()) return
        runCatching { sink?.log(message.take(MAX_LOG_LEN)) }
    }

    fun setKey(key: String, value: String) {
        if (key.isBlank()) return
        runCatching { sink?.setCustomKey(key, value.take(MAX_KEY_VALUE_LEN)) }
    }

    fun setKey(key: String, value: Boolean) {
        if (key.isBlank()) return
        runCatching { sink?.setCustomKey(key, value) }
    }

    fun setKey(key: String, value: Int) {
        if (key.isBlank()) return
        runCatching { sink?.setCustomKey(key, value) }
    }

    fun setKey(key: String, value: Long) {
        if (key.isBlank()) return
        runCatching { sink?.setCustomKey(key, value) }
    }

    fun setUserId(userId: String) {
        runCatching { sink?.setUserId(userId.take(256)) }
    }

    fun recordException(throwable: Throwable, context: String? = null) {
        if (throwable is CancellationException) return
        runCatching {
            if (!context.isNullOrBlank()) {
                sink?.log(context.take(MAX_LOG_LEN))
            }
            sink?.recordException(throwable)
        }
    }

    fun sendUnsentReports() {
        runCatching { sink?.sendUnsentReports() }
    }
}
