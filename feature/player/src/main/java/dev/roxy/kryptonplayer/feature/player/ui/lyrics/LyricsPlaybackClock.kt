// Ported & adapted from Mochy Music's PlaybackClock.kt:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import android.view.animation.AnimationUtils
import androidx.annotation.MainThread
import kotlin.math.abs
import kotlin.math.exp

/**
 * Vsync-pinned smooth playback clock bridging libmpv's ~100ms `time-pos` ticks
 * so karaoke sweeps, interlude dots, and scroll anchors run cleanly at 60/120fps.
 */
@MainThread
internal class LyricsPlaybackClock(
    private val positionMs: () -> Long,
    private val isPlaying: () -> Boolean,
    private val playbackSpeed: () -> Float,
) {
    private var lastAnchorPosMs: Long = positionMs()
    private var lastAnchorWallMs: Long = nowMs()
    private var lastSpeed: Float = playbackSpeed().coerceIn(0.25f, 4f)
    private var smoothedMs: Double = lastAnchorPosMs.toDouble()
    private var lastTickWallMs: Long = lastAnchorWallMs
    private var wasPlaying: Boolean = isPlaying()

    private fun nowMs(): Long = AnimationUtils.currentAnimationTimeMillis()

    fun syncAnchor(newPosMs: Long, playing: Boolean, speed: Float = playbackSpeed()) {
        val safeSpeed = speed.coerceIn(0.25f, 4f)
        if (newPosMs == lastAnchorPosMs && playing == wasPlaying && safeSpeed == lastSpeed) {
            return
        }
        val now = nowMs()
        val gap = abs(newPosMs - smoothedMs)
        lastAnchorPosMs = newPosMs
        lastAnchorWallMs = now
        lastSpeed = safeSpeed
        if (!playing || !wasPlaying || gap > SNAP_THRESHOLD_MS) {
            smoothedMs = newPosMs.toDouble()
            lastTickWallMs = now
        }
        wasPlaying = playing
    }

    /** Returns the interpolated playback position in milliseconds, pinned to vsync. */
    fun currentMs(): Long {
        val now = nowMs()
        val playing = isPlaying()
        val reported = positionMs()
        val speed = playbackSpeed().coerceIn(0.25f, 4f)

        if (reported != lastAnchorPosMs || playing != wasPlaying || speed != lastSpeed) {
            syncAnchor(reported, playing, speed)
        }

        if (!playing) {
            smoothedMs = reported.toDouble()
            lastTickWallMs = now
            return reported.coerceAtLeast(0L)
        }

        val maxCarryMs = (CARRY_MAX_MS / speed).toLong().coerceAtLeast(350L)
        val carryMs = (now - lastAnchorWallMs).coerceIn(0L, maxCarryMs)
        val predicted = lastAnchorPosMs.toDouble() + carryMs.toDouble() * speed.toDouble()
        val elapsed = (now - lastTickWallMs).coerceIn(0L, 120L).toDouble()
        lastTickWallMs = now

        val gap = predicted - smoothedMs
        smoothedMs = if (abs(gap) > SNAP_THRESHOLD_MS) {
            predicted
        } else {
            predicted - gap * exp(-elapsed / PULL_TIME_MS)
        }
        return smoothedMs.toLong().coerceAtLeast(0L)
    }

    companion object {
        private const val CARRY_MAX_MS = 2_000L
        private const val PULL_TIME_MS = 60.0
        private const val SNAP_THRESHOLD_MS = 250.0
    }
}
