// Ported & adapted from Mochy Music's LyricsStagger.kt:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import kotlin.math.abs
import kotlin.math.exp

/**
 * Critically-damped cascade follow-through applied purely via `graphicsLayer { translationY }`,
 * giving upcoming rows Mochi Music's silky staggered catch-up wave during auto-scroll.
 */
@Stable
internal class LyricsStaggerController {
    private val lags = HashMap<Int, Float>()
    private val velocities = HashMap<Int, Float>()
    private var anchorRow = 0
    val tick = mutableIntStateOf(0)
    val hasMotionState = mutableStateOf(false)

    fun setAnchor(row: Int) {
        anchorRow = row
    }

    fun holdBack(rowIndex: Int, deltaPx: Float) {
        if (rowIndex <= anchorRow || abs(deltaPx) < 0.1f) return
        val current = lags[rowIndex] ?: 0f
        lags[rowIndex] = (current + deltaPx).coerceIn(-MAX_LAG_PX, MAX_LAG_PX)
        if (!hasMotionState.value) hasMotionState.value = true
        tick.intValue += 1
    }

    fun lagOf(rowIndex: Int): Float = lags[rowIndex] ?: 0f

    fun hasMotion(): Boolean = lags.isNotEmpty()

    fun step(dtSec: Float): Boolean {
        val clampedDt = dtSec.coerceIn(0f, 0.064f)
        if (clampedDt <= 0f || lags.isEmpty()) {
            hasMotionState.value = false
            return false
        }
        val toRemove = ArrayList<Int>()
        for ((row, lag) in lags) {
            val dist = (row - anchorRow).coerceIn(1, 9)
            val lagMs = STAGGER_LAG_PER_ROW_MS * dist
            val omega = 1000f / lagMs
            val v = velocities[row] ?: 0f
            val e = exp(-omega * clampedDt)
            val tmp = (v + omega * lag) * clampedDt
            val nextLag = (lag + tmp) * e
            val nextV = (v - omega * tmp) * e
            if (abs(nextLag) < 0.3f && abs(nextV) < 4f) {
                toRemove.add(row)
            } else {
                lags[row] = nextLag
                velocities[row] = nextV
            }
        }
        toRemove.forEach { row ->
            lags.remove(row)
            velocities.remove(row)
        }
        val active = lags.isNotEmpty()
        hasMotionState.value = active
        tick.intValue += 1
        return active
    }

    fun clear() {
        if (lags.isNotEmpty() || velocities.isNotEmpty()) {
            lags.clear()
            velocities.clear()
            hasMotionState.value = false
            tick.intValue += 1
        }
    }

    companion object {
        private const val STAGGER_LAG_PER_ROW_MS = 55f
        private const val MAX_LAG_PX = 260f
    }
}
