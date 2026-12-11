package dev.roxy.kryptonplayer.core.data.sandbox

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.Process
import dev.roxy.kryptonplayer.core.data.archive.SafeArchiveRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

data class SandboxInspectionResult(
    val ok: Boolean,
    val safeCount: Int,
    val blockedCount: Int,
    val blockedReasons: List<String>,
    val isolatedProcessUsed: Boolean,
    val error: String? = null,
)

data class SandboxPayloadVerdict(
    val isSafe: Boolean,
    val detectedKind: String,
    val reason: String? = null,
    val isolatedProcessUsed: Boolean,
)

/**
 * Host-side client for [TorrentSandboxService] following Mochi's isolated sandbox pattern.
 * Binds `:torrent_sandbox` asynchronously on an IPC executor, passes read-only file descriptors,
 * and falls back gracefully to in-process [SafeArchiveRules] scanning if an OEM ROM blocks
 * isolated process binding.
 */
object TorrentSandbox {

    private const val BIND_TIMEOUT_MS = 6_000L

    private val lock = ReentrantLock()
    private val condition = lock.newCondition()
    private val ipcExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "krypton-sandbox-ipc").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var remoteBinder: IBinder? = null
    private var isBinding: Boolean = false
    private var activeTransactions: Int = 0

    private val deathRecipient = IBinder.DeathRecipient {
        lock.withLock {
            remoteBinder = null
            isBinding = false
            condition.signalAll()
        }
    }

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null) {
                runCatching { service.linkToDeath(deathRecipient, 0) }
            }
            lock.withLock {
                remoteBinder = service
                isBinding = false
                condition.signalAll()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            lock.withLock {
                remoteBinder = null
                isBinding = false
                condition.signalAll()
            }
        }

        override fun onBindingDied(name: ComponentName?) {
            lock.withLock {
                remoteBinder = null
                isBinding = false
                condition.signalAll()
            }
        }

        override fun onNullBinding(name: ComponentName?) {
            lock.withLock {
                remoteBinder = null
                isBinding = false
                condition.signalAll()
            }
        }
    }

    fun isSandboxProcess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Process.isIsolated()
        } else {
            Process.myUid() % 100_000 in 90_000..99_999
        }

    fun warm(context: Context) {
        if (isSandboxProcess()) return
        val appCtx = context.applicationContext
        appContext = appCtx
        ipcExecutor.execute {
            runCatching { getOrBindService(appCtx) }
        }
    }

    fun unbindIfIdle() {
        val ctx = appContext ?: return
        val shouldUnbind = lock.withLock {
            if (activeTransactions == 0 && (remoteBinder != null || isBinding)) {
                remoteBinder?.let { runCatching { it.unlinkToDeath(deathRecipient, 0) } }
                remoteBinder = null
                isBinding = false
                condition.signalAll()
                true
            } else {
                false
            }
        }
        if (shouldUnbind) {
            runCatching { ctx.unbindService(serviceConnection) }
        }
    }

    suspend fun inspectZip(context: Context, zipFile: File): SandboxInspectionResult = withContext(Dispatchers.IO) {
        if (!zipFile.exists() || !zipFile.isFile) {
            return@withContext SandboxInspectionResult(
                ok = false,
                safeCount = 0,
                blockedCount = 0,
                blockedReasons = emptyList(),
                isolatedProcessUsed = false,
                error = "Archive file does not exist",
            )
        }

        val bundle = transactWithFile(
            context = context,
            file = zipFile,
            transactionCode = TorrentSandboxService.TRANSACTION_INSPECT_ZIP,
        )
        if (bundle != null) {
            return@withContext SandboxInspectionResult(
                ok = bundle.getBoolean(TorrentSandboxService.KEY_OK, false),
                safeCount = bundle.getInt(TorrentSandboxService.KEY_SAFE_COUNT, 0),
                blockedCount = bundle.getInt(TorrentSandboxService.KEY_BLOCKED_COUNT, 0),
                blockedReasons = bundle.getStringArrayList(TorrentSandboxService.KEY_BLOCKED_SAMPLES).orEmpty(),
                isolatedProcessUsed = true,
                error = bundle.getString(TorrentSandboxService.KEY_ERROR),
            )
        }

        val fallback = runCatching {
            FileInputStream(zipFile).use { SafeArchiveRules.inspectZipStream(it) }
        }.getOrNull()
            ?: return@withContext SandboxInspectionResult(
                ok = false,
                safeCount = 0,
                blockedCount = 0,
                blockedReasons = emptyList(),
                isolatedProcessUsed = false,
                error = "Failed to inspect archive",
            )

        SandboxInspectionResult(
            ok = fallback.ok,
            safeCount = fallback.safeCount,
            blockedCount = fallback.blockedCount,
            blockedReasons = fallback.blockedSamples,
            isolatedProcessUsed = false,
            error = fallback.error,
        )
    }

    suspend fun inspectPayload(context: Context, file: File): SandboxPayloadVerdict = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            return@withContext SandboxPayloadVerdict(
                isSafe = false,
                detectedKind = "MISSING",
                reason = "Payload file does not exist",
                isolatedProcessUsed = false,
            )
        }

        val bundle = transactWithFile(
            context = context,
            file = file,
            transactionCode = TorrentSandboxService.TRANSACTION_INSPECT_PAYLOAD,
        )
        if (bundle != null) {
            return@withContext SandboxPayloadVerdict(
                isSafe = bundle.getBoolean(TorrentSandboxService.KEY_SAFE, false),
                detectedKind = bundle.getString(TorrentSandboxService.KEY_DETECTED_KIND, "OTHER"),
                reason = bundle.getString(TorrentSandboxService.KEY_REASON),
                isolatedProcessUsed = true,
            )
        }

        val fallback = runCatching {
            FileInputStream(file).use { SafeArchiveRules.inspectPayloadStream(it) }
        }.getOrNull()
            ?: return@withContext SandboxPayloadVerdict(
                isSafe = false,
                detectedKind = "ERROR",
                reason = "Failed to inspect payload",
                isolatedProcessUsed = false,
            )

        SandboxPayloadVerdict(
            isSafe = fallback.isSafe,
            detectedKind = fallback.detectedKind,
            reason = fallback.reason,
            isolatedProcessUsed = false,
        )
    }

    private fun transactWithFile(
        context: Context,
        file: File,
        transactionCode: Int,
    ): Bundle? {
        if (isSandboxProcess()) return null
        val binder = getOrBindService(context) ?: return null
        lock.withLock { activeTransactions++ }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                data.writeInterfaceToken(TorrentSandboxService.DESCRIPTOR)
                pfd.writeToParcel(data, 0)
                binder.transact(transactionCode, data, reply, 0)
                reply.readException()
                reply.readBundle(TorrentSandbox::class.java.classLoader)
            }
        } catch (_: Throwable) {
            lock.withLock {
                if (remoteBinder === binder) {
                    remoteBinder = null
                }
            }
            null
        } finally {
            data.recycle()
            reply.recycle()
            lock.withLock { activeTransactions = (activeTransactions - 1).coerceAtLeast(0) }
        }
    }

    private fun getOrBindService(context: Context): IBinder? {
        if (Looper.myLooper() == Looper.getMainLooper()) return null
        val appCtx = context.applicationContext
        var shouldBind = false

        lock.withLock {
            appContext = appCtx
            val current = remoteBinder
            if (current != null && current.isBinderAlive) {
                return current
            }
            remoteBinder = null
            if (!isBinding) {
                isBinding = true
                shouldBind = true
            }
        }

        if (shouldBind) {
            val intent = Intent(appCtx, TorrentSandboxService::class.java)
            val bound = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    appCtx.bindService(intent, Context.BIND_AUTO_CREATE, ipcExecutor, serviceConnection)
                } else {
                    appCtx.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
                }
            } catch (_: Throwable) {
                false
            }
            if (!bound) {
                lock.withLock {
                    isBinding = false
                    condition.signalAll()
                }
                return null
            }
        }

        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(BIND_TIMEOUT_MS)
        var timedOut = false
        val binderResult = lock.withLock {
            while (remoteBinder == null && isBinding) {
                val remainingNs = deadlineNs - System.nanoTime()
                if (remainingNs <= 0L) {
                    isBinding = false
                    timedOut = true
                    break
                }
                try {
                    condition.awaitNanos(remainingNs)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    isBinding = false
                    timedOut = true
                    break
                }
            }
            remoteBinder?.takeIf { it.isBinderAlive }
        }

        if (timedOut && binderResult == null) {
            runCatching { appCtx.unbindService(serviceConnection) }
        }
        return binderResult
    }
}
