package dev.roxy.kryptonplayer.feature.player.mpv

import `is`.xyz.mpv.MPVLib
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class LiveSubtitleCue(
    val text: String = "",
    val startMs: Long = -1L,
    val endMs: Long = -1L,
    val cueSeq: Long = 0L,
)

/**
 * Isolated observer bridging libmpv's `sub-text` / `sub-start` / `sub-end` properties
 * to the optional Compose Subtitle Animation overlay, and single source of truth for
 * suppressing native mpv subtitle rendering while the overlay is active.
 */
object MpvLiveSubtitleObserver : MPVLib.EventObserver {
    private val bitmapSubtitleCodecs = setOf(
        "hdmv_pgs_subtitle",
        "pgssub",
        "dvd_subtitle",
        "vobsub",
        "dvb_subtitle",
        "xsub",
    )

    private val _currentCue = MutableStateFlow(LiveSubtitleCue())
    val currentCue: StateFlow<LiveSubtitleCue> = _currentCue.asStateFlow()

    private val ownerLock = Any()
    private val activeOwners = mutableSetOf<Any>()

    @Volatile
    private var overlaySuppressionRequested: Boolean = false

    @Volatile
    private var observingRegistered: Boolean = false

    @Volatile
    private var cachedStartMs: Long = -1L

    @Volatile
    private var cachedEndMs: Long = -1L

    fun attach(owner: Any) {
        val shouldRegister = synchronized(ownerLock) {
            val wasEmpty = activeOwners.isEmpty()
            activeOwners.add(owner)
            wasEmpty
        }
        if (shouldRegister) {
            PlaybackSession.addObserver(this)
        }
        ensureObserving()
    }

    fun detach(owner: Any) {
        val nowEmpty = synchronized(ownerLock) {
            activeOwners.remove(owner)
            activeOwners.isEmpty()
        }
        if (nowEmpty) {
            PlaybackSession.removeObserver(this)
            clearCue()
            setOverlaySuppressed(false)
        }
    }

    fun isBitmapSubtitleCodec(codec: String?): Boolean {
        val norm = codec?.trim()?.lowercase(Locale.US) ?: return false
        return norm in bitmapSubtitleCodecs
    }

    /** Used by every `sub-visibility` write site so native subs never overwrite overlay suppression. */
    fun effectiveSubVisibility(): String = if (overlaySuppressionRequested) "no" else "yes"

    fun setOverlaySuppressed(suppressed: Boolean) {
        val changed = overlaySuppressionRequested != suppressed
        overlaySuppressionRequested = suppressed
        if (changed && PlaybackSession.isInitialized) {
            PlaybackSession.setPropertyString("sub-visibility", effectiveSubVisibility())
        } else if (!suppressed && PlaybackSession.isInitialized) {
            // Ensure native subs are visibly restored when overlay turns off or disposes.
            PlaybackSession.setPropertyString("sub-visibility", "yes")
        }
    }

    fun ensureObserving() {
        if (!PlaybackSession.isInitialized || observingRegistered) return
        observingRegistered = true
        PlaybackSession.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)
        PlaybackSession.observeProperty("sub-start", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        PlaybackSession.observeProperty("sub-end", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
    }

    fun resetSessionState() {
        observingRegistered = false
        cachedStartMs = -1L
        cachedEndMs = -1L
        _currentCue.value = LiveSubtitleCue()
    }

    fun clearCue() {
        cachedStartMs = -1L
        cachedEndMs = -1L
        val prev = _currentCue.value
        if (prev.text.isNotEmpty()) {
            _currentCue.value = LiveSubtitleCue(text = "", cueSeq = prev.cueSeq)
        }
    }

    private fun Double?.toValidMs(): Long {
        if (this == null || !this.isFinite() || this < 0.0) return -1L
        return (this * 1000.0).toLong()
    }

    override fun eventProperty(property: String) {
        when (property) {
            "sub-text" -> clearCue()
            "sub-start" -> {
                cachedStartMs = -1L
                val cur = _currentCue.value
                if (cur.text.isNotEmpty()) _currentCue.value = cur.copy(startMs = -1L)
            }
            "sub-end" -> {
                cachedEndMs = -1L
                val cur = _currentCue.value
                if (cur.text.isNotEmpty()) _currentCue.value = cur.copy(endMs = -1L)
            }
        }
    }

    override fun eventProperty(property: String, value: Long) = Unit

    override fun eventProperty(property: String, value: Boolean) = Unit

    override fun eventProperty(property: String, value: String) {
        if (property != "sub-text") return
        val cleaned = value.trim()
        if (cleaned.isEmpty()) {
            clearCue()
            return
        }
        val start = runCatching { PlaybackSession.getPropertyDouble("sub-start") }.getOrNull().toValidMs()
        val end = runCatching { PlaybackSession.getPropertyDouble("sub-end") }.getOrNull().toValidMs()
        cachedStartMs = start
        cachedEndMs = end
        val prev = _currentCue.value
        val nextSeq = if (prev.text != cleaned || (start >= 0L && start != prev.startMs)) {
            prev.cueSeq + 1L
        } else {
            prev.cueSeq
        }
        if (prev.text != cleaned || prev.startMs != start || prev.endMs != end || nextSeq != prev.cueSeq) {
            _currentCue.value = LiveSubtitleCue(
                text = cleaned,
                startMs = start,
                endMs = end,
                cueSeq = nextSeq,
            )
        }
    }

    override fun eventProperty(property: String, value: Double) {
        when (property) {
            "sub-start" -> {
                val ms = value.toValidMs()
                cachedStartMs = ms
                val cur = _currentCue.value
                if (cur.text.isNotEmpty() && cur.startMs != ms) {
                    _currentCue.value = cur.copy(startMs = ms)
                }
            }
            "sub-end" -> {
                val ms = value.toValidMs()
                cachedEndMs = ms
                val cur = _currentCue.value
                if (cur.text.isNotEmpty() && cur.endMs != ms) {
                    _currentCue.value = cur.copy(endMs = ms)
                }
            }
        }
    }

    override fun eventProperty(property: String, value: MPVNode) = Unit

    override fun event(eventId: Int, data: MPVNode) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> clearCue()
            MPVLib.MpvEvent.MPV_EVENT_SHUTDOWN -> resetSessionState()
        }
    }
}
