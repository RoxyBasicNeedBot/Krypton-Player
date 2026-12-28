package dev.roxy.kryptonplayer.feature.player.mpv

import android.app.ActivityManager
import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import dev.roxy.kryptonplayer.core.model.DecoderPriority

object VideoCodecSupportInspector {
    private val SOFTWARE_DECODER_PREFIXES = listOf(
        "OMX.google.",
        "c2.android.",
        "OMX.SEC.avc.sw.",
        "OMX.ffmpeg.",
    )

    // Spreadtrum/Unisoc legacy OMX HEVC decoder crashes with ERROR(0x80001020) and
    // "Both surface and native_window are NULL" on 10-bit HEVC and MKV/MP4 HEVC streams
    // missing Annex-B extradata. Decode HEVC in software from frame 0 on these devices.
    private val UNSAFE_HEVC_HWDEC_PREFIXES = listOf(
        "OMX.sprd.",
    )

    private val MIME_TO_MPV_CODEC = listOf(
        "video/avc" to "h264",
        "video/hevc" to "hevc",
        "video/x-vnd.on2.vp9" to "vp9",
        "video/x-vnd.on2.vp8" to "vp8",
        "video/av01" to "av1",
        "video/mp4v-es" to "mpeg4",
        "video/mpeg2" to "mpeg2video",
        "video/wvc1" to "vc1",
    )

    fun resolveHwdecOption(priority: DecoderPriority): String = when (priority) {
        DecoderPriority.PREFER_APP -> "no"
        DecoderPriority.DEVICE_ONLY -> if (isLegacyUnisocDevice()) "mediacodec-copy" else "mediacodec,mediacodec-copy"
        DecoderPriority.PREFER_DEVICE -> if (isLegacyUnisocDevice()) "mediacodec-copy,no" else "mediacodec,mediacodec-copy,no"
    }

    fun resolveSupportedHwdecCodecs(priority: DecoderPriority): String {
        if (priority == DecoderPriority.PREFER_APP) return ""
        return runCatching {
            val codecInfos = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            val hardwareMimes = mutableSetOf<String>()
            for (info in codecInfos) {
                if (info.isEncoder) continue
                if (!isHardwareDecoder(info)) continue
                for (type in info.supportedTypes) {
                    val mime = type.lowercase()
                    if (
                        mime == "video/hevc" &&
                        priority != DecoderPriority.DEVICE_ONLY &&
                        UNSAFE_HEVC_HWDEC_PREFIXES.any { info.name.startsWith(it, ignoreCase = true) }
                    ) {
                        continue
                    }
                    hardwareMimes += mime
                }
            }
            MIME_TO_MPV_CODEC
                .filter { (mime, _) -> mime in hardwareMimes }
                .joinToString(",") { (_, mpvName) -> mpvName }
        }.getOrDefault("h264,hevc,vp9")
    }

    @Volatile
    private var cachedLegacyUnisoc: Boolean? = null

    @Volatile
    private var cachedLowEndDevice: Boolean? = null

    fun isLegacyUnisocDevice(): Boolean {
        cachedLegacyUnisoc?.let { return it }
        val detected = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                !info.isEncoder && UNSAFE_HEVC_HWDEC_PREFIXES.any { prefix ->
                    info.name.startsWith(prefix, ignoreCase = true)
                }
            }
        }.getOrDefault(false)
        cachedLegacyUnisoc = detected
        return detected
    }

    fun isLowEndDevice(context: Context): Boolean {
        cachedLowEndDevice?.let { return it }
        val detected = isLegacyUnisocDevice() || runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching false
            if (am.isLowRamDevice) return@runCatching true
            val memInfo = ActivityManager.MemoryInfo()
            am.getMemoryInfo(memInfo)
            memInfo.totalMem in 1L..4_500_000_000L
        }.getOrDefault(false)
        cachedLowEndDevice = detected
        return detected
    }

    private fun isHardwareDecoder(info: MediaCodecInfo): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return info.isHardwareAccelerated
        }
        val name = info.name
        return SOFTWARE_DECODER_PREFIXES.none { name.startsWith(it, ignoreCase = true) }
    }
}
