package dev.roxy.kryptonplayer.core.data.sandbox

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import dev.roxy.kryptonplayer.core.data.archive.PayloadScanVerdict
import dev.roxy.kryptonplayer.core.data.archive.SafeArchiveRules
import dev.roxy.kryptonplayer.core.data.archive.ZipScanVerdict

/**
 * Isolated Android service (`android:isolatedProcess="true"`, `android:process=":torrent_sandbox"`)
 * that inspects untrusted ZIP/CBZ archives and raw `.torrent` / payload headers purely over
 * read-only [ParcelFileDescriptor] streams via Binder IPC with zero filesystem or network access.
 */
class TorrentSandboxService : Service() {

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DESCRIPTOR)
                return true
            }
            return when (code) {
                TRANSACTION_INSPECT_ZIP -> {
                    data.enforceInterface(DESCRIPTOR)
                    val bundle = handleInspectZip(data)
                    reply?.writeNoException()
                    reply?.writeBundle(bundle)
                    true
                }

                TRANSACTION_INSPECT_PAYLOAD -> {
                    data.enforceInterface(DESCRIPTOR)
                    val bundle = handleInspectPayload(data)
                    reply?.writeNoException()
                    reply?.writeBundle(bundle)
                    true
                }

                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private fun handleInspectZip(data: Parcel): Bundle {
        val verdict: ZipScanVerdict = try {
            val pfd = ParcelFileDescriptor.CREATOR.createFromParcel(data)
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
                SafeArchiveRules.inspectZipStream(stream)
            }
        } catch (t: Throwable) {
            ZipScanVerdict(
                ok = false,
                safeCount = 0,
                blockedCount = 0,
                blockedSamples = emptyList(),
                totalDeclaredBytes = 0L,
                error = t.message ?: "Isolated ZIP inspection failed",
            )
        }

        return Bundle().apply {
            putBoolean(KEY_OK, verdict.ok)
            putString(KEY_ERROR, verdict.error)
            putInt(KEY_SAFE_COUNT, verdict.safeCount)
            putInt(KEY_BLOCKED_COUNT, verdict.blockedCount)
            putStringArrayList(KEY_BLOCKED_SAMPLES, ArrayList(verdict.blockedSamples))
            putLong(KEY_TOTAL_DECLARED_BYTES, verdict.totalDeclaredBytes)
        }
    }

    private fun handleInspectPayload(data: Parcel): Bundle {
        val verdict: PayloadScanVerdict = try {
            val pfd = ParcelFileDescriptor.CREATOR.createFromParcel(data)
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
                SafeArchiveRules.inspectPayloadStream(stream)
            }
        } catch (t: Throwable) {
            PayloadScanVerdict(
                isSafe = false,
                detectedKind = "ERROR",
                reason = t.message ?: "Isolated payload inspection failed",
            )
        }

        return Bundle().apply {
            putBoolean(KEY_SAFE, verdict.isSafe)
            putString(KEY_DETECTED_KIND, verdict.detectedKind)
            putString(KEY_REASON, verdict.reason)
        }
    }

    companion object {
        const val DESCRIPTOR = "dev.roxy.kryptonplayer.core.data.sandbox.ITorrentSandbox"
        const val TRANSACTION_INSPECT_ZIP = IBinder.FIRST_CALL_TRANSACTION + 1
        const val TRANSACTION_INSPECT_PAYLOAD = IBinder.FIRST_CALL_TRANSACTION + 2

        const val KEY_OK = "ok"
        const val KEY_ERROR = "error"
        const val KEY_SAFE_COUNT = "safe_count"
        const val KEY_BLOCKED_COUNT = "blocked_count"
        const val KEY_BLOCKED_SAMPLES = "blocked_samples"
        const val KEY_TOTAL_DECLARED_BYTES = "total_declared_bytes"

        const val KEY_SAFE = "safe"
        const val KEY_DETECTED_KIND = "detected_kind"
        const val KEY_REASON = "reason"
    }
}
