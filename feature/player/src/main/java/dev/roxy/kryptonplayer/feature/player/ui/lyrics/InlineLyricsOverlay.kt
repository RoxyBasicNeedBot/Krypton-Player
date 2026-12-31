package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsData
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsLine
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsParser
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private const val INLINE_LEAD_IN_MS = 300L
private const val INLINE_INTERLUDE_MIN_GAP_MS = 4_000L
private const val INLINE_HOLD_BEFORE_INTERLUDE_MS = 2_500L

@RequiresApi(Build.VERSION_CODES.S)
private object InlineLyricsBlurFactory {
    private val cache = ConcurrentHashMap<Int, RenderEffect>()

    fun decal(radiusPx: Float): RenderEffect? {
        if (radiusPx < 0.5f) return null
        val bucket = (radiusPx * 2f).roundToInt().coerceIn(1, 24)
        return cache.getOrPut(bucket) {
            val r = bucket / 2f
            AndroidRenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL).asComposeRenderEffect()
        }
    }
}

private sealed interface InlineLyricsFocus {
    data class Interlude(val startMs: Long, val endMs: Long, val nextLineIdx: Int) : InlineLyricsFocus
    data class Line(val lineIndex: Int) : InlineLyricsFocus
}

/**
 * Passive floating 3-5 line Mochi-animated lyrics block rendered directly inside [PlayerContentFrame]
 * above `MPVView` and underneath `PlayerGestures` — zero dark sheet, zero header, zero scrubber,
 * so live video playback and every touch gesture remain completely unobstructed.
 */
@Composable
fun InlineLyricsOverlay(
    lyricsData: LyricsData,
    playerPreferences: PlayerPreferences,
    playerPosMs: Long,
    playbackSpeed: Float,
    isPlaying: Boolean,
    controlsVisible: Boolean,
    isInPip: Boolean,
    avoidBottomSubtitles: Boolean,
    modifier: Modifier = Modifier,
) {
    if (isInPip) return
    val nonBlankLines = remember(lyricsData) {
        lyricsData.lines.filter { it.text.isNotBlank() }
    }
    if (!lyricsData.isSynced || nonBlankLines.isEmpty()) return

    val latestPos by rememberUpdatedState(playerPosMs)
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestSpeed by rememberUpdatedState(playbackSpeed)

    val clock = remember(lyricsData) {
        LyricsPlaybackClock(
            positionMs = { latestPos },
            isPlaying = { latestPlaying },
            playbackSpeed = { latestSpeed },
        )
    }
    LaunchedEffect(playerPosMs, isPlaying, playbackSpeed) {
        clock.syncAnchor(playerPosMs, isPlaying, playbackSpeed)
    }

    val syncOffsetMs = playerPreferences.lyricsSyncOffset.toLong()
    val livePosMsState = remember(lyricsData) { mutableLongStateOf(playerPosMs + syncOffsetMs) }
    LaunchedEffect(lyricsData, isPlaying, syncOffsetMs) {
        var lastTick = latestPos
        while (true) {
            livePosMsState.longValue = clock.currentMs() + syncOffsetMs
            if (!latestPlaying && latestPos == lastTick) {
                delay(180L)
            } else {
                lastTick = latestPos
                withFrameNanos { }
            }
        }
    }

    val focus by remember(nonBlankLines) {
        derivedStateOf {
            val pos = livePosMsState.longValue
            val firstStart = nonBlankLines.first().timeMs
            if (firstStart >= INLINE_INTERLUDE_MIN_GAP_MS && pos < firstStart - INLINE_LEAD_IN_MS) {
                return@derivedStateOf InlineLyricsFocus.Interlude(0L, firstStart, 0)
            }
            val idx = LyricsParser.findCurrentLineIndex(nonBlankLines, pos, leadMs = INLINE_LEAD_IN_MS)
            if (idx < 0) return@derivedStateOf InlineLyricsFocus.Line(0)
            val current = nonBlankLines[idx]
            val next = nonBlankLines.getOrNull(idx + 1)
            if (next != null) {
                val interludeStart = current.timeMs + INLINE_HOLD_BEFORE_INTERLUDE_MS
                val gap = next.timeMs - interludeStart
                if (gap >= INLINE_INTERLUDE_MIN_GAP_MS && pos >= interludeStart && pos < next.timeMs - INLINE_LEAD_IN_MS) {
                    return@derivedStateOf InlineLyricsFocus.Interlude(interludeStart, next.timeMs, idx + 1)
                }
            }
            InlineLyricsFocus.Line(idx)
        }
    }

    val bottomClearance by animateDpAsState(
        targetValue = when {
            avoidBottomSubtitles && controlsVisible -> 156.dp
            avoidBottomSubtitles -> 92.dp
            controlsVisible -> 104.dp
            else -> 32.dp
        },
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "inlineLyricsBottom",
    )

    val activeFontSp = playerPreferences.lyricsTextSize.toFloat().coerceIn(18f, 28f)
    val karaokeEnabled = playerPreferences.lyricsMode != "PLAIN"
    val blurEnabled = playerPreferences.lyricsLineBlur

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(bottom = bottomClearance),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedContent(
            targetState = focus,
            transitionSpec = {
                (fadeIn(tween(260)) + slideInVertically(tween(320)) { it / 4 }) togetherWith
                    (fadeOut(tween(180)) + slideOutVertically(tween(220)) { -it / 5 })
            },
            label = "inlineLyricsWindow",
            modifier = Modifier.widthIn(max = 700.dp).fillMaxWidth(),
        ) { target ->
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when (target) {
                    is InlineLyricsFocus.Interlude -> {
                        LyricsInterludeRow(
                            startMs = target.startMs,
                            endMs = target.endMs,
                            active = true,
                            isPlaying = isPlaying,
                            positionProvider = { clock.currentMs() + syncOffsetMs },
                            centered = true,
                            modifier = Modifier.widthIn(max = 120.dp),
                        )
                        // Peek up to 2 upcoming lines softly underneath interlude dots
                        val next1 = nonBlankLines.getOrNull(target.nextLineIdx)
                        val next2 = nonBlankLines.getOrNull(target.nextLineIdx + 1)
                        if (next1 != null) {
                            InlineFloatingLine(
                                text = next1.text,
                                role = InlineLineRole.UPCOMING_NEAR,
                                fontSp = activeFontSp,
                                blurEnabled = blurEnabled,
                                karaokeEnabled = false,
                                startMs = next1.timeMs,
                                endMs = next1.timeMs + 3000L,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                        if (next2 != null) {
                            InlineFloatingLine(
                                text = next2.text,
                                role = InlineLineRole.UPCOMING_FAR,
                                fontSp = activeFontSp,
                                blurEnabled = blurEnabled,
                                karaokeEnabled = false,
                                startMs = next2.timeMs,
                                endMs = next2.timeMs + 3000L,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                    }

                    is InlineLyricsFocus.Line -> {
                        val idx = target.lineIndex
                        val past = nonBlankLines.getOrNull(idx - 1)
                        val active = nonBlankLines.getOrNull(idx)
                        val next1 = nonBlankLines.getOrNull(idx + 1)
                        val next2 = nonBlankLines.getOrNull(idx + 2)

                        if (past != null) {
                            InlineFloatingLine(
                                text = past.text,
                                role = InlineLineRole.PAST,
                                fontSp = activeFontSp,
                                blurEnabled = blurEnabled,
                                karaokeEnabled = false,
                                startMs = past.timeMs,
                                endMs = active?.timeMs ?: (past.timeMs + 3000L),
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                        if (active != null) {
                            val activeEnd = resolveActiveEndMs(active, next1)
                            InlineFloatingLine(
                                text = active.text,
                                role = InlineLineRole.ACTIVE,
                                fontSp = activeFontSp,
                                blurEnabled = false,
                                karaokeEnabled = karaokeEnabled,
                                startMs = active.timeMs,
                                endMs = activeEnd,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                        if (next1 != null) {
                            InlineFloatingLine(
                                text = next1.text,
                                role = InlineLineRole.UPCOMING_NEAR,
                                fontSp = activeFontSp,
                                blurEnabled = blurEnabled,
                                karaokeEnabled = false,
                                startMs = next1.timeMs,
                                endMs = next1.timeMs + 3000L,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                        if (next2 != null) {
                            InlineFloatingLine(
                                text = next2.text,
                                role = InlineLineRole.UPCOMING_FAR,
                                fontSp = activeFontSp,
                                blurEnabled = blurEnabled,
                                karaokeEnabled = false,
                                startMs = next2.timeMs,
                                endMs = next2.timeMs + 3000L,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                            )
                        }
                    }
                }
            }
        }
    }
}

private enum class InlineLineRole {
    PAST,
    ACTIVE,
    UPCOMING_NEAR,
    UPCOMING_FAR,
}

@Composable
private fun InlineFloatingLine(
    text: String,
    role: InlineLineRole,
    fontSp: Float,
    blurEnabled: Boolean,
    karaokeEnabled: Boolean,
    startMs: Long,
    endMs: Long,
    isPlaying: Boolean,
    positionProvider: () -> Long,
) {
    val isActive = role == InlineLineRole.ACTIVE
    val targetAlpha = when (role) {
        InlineLineRole.ACTIVE -> 1.0f
        InlineLineRole.UPCOMING_NEAR -> 0.62f
        InlineLineRole.PAST -> 0.42f
        InlineLineRole.UPCOMING_FAR -> 0.36f
    }
    val targetScale = when (role) {
        InlineLineRole.ACTIVE -> 1.03f
        InlineLineRole.UPCOMING_NEAR -> 0.88f
        InlineLineRole.PAST -> 0.84f
        InlineLineRole.UPCOMING_FAR -> 0.80f
    }
    val targetBlurPx = if (!blurEnabled || isActive) {
        0f
    } else {
        when (role) {
            InlineLineRole.PAST -> 2.0f
            InlineLineRole.UPCOMING_NEAR -> 1.5f
            InlineLineRole.UPCOMING_FAR -> 3.0f
            InlineLineRole.ACTIVE -> 0f
        }
    }

    val alpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(260), label = "inlAlpha")
    val scale by animateFloatAsState(targetValue = targetScale, animationSpec = tween(260), label = "inlScale")
    val baseColor by animateColorAsState(
        targetValue = if (isActive) Color.White else Color.White.copy(alpha = 0.90f),
        animationSpec = tween(240),
        label = "inlColor",
    )

    var sweepProgress by remember(startMs, endMs, text) {
        mutableFloatStateOf(if (role == InlineLineRole.PAST) 1f else 0f)
    }
    LaunchedEffect(isActive, karaokeEnabled, isPlaying, startMs, endMs, text) {
        if (!isActive || !karaokeEnabled) {
            sweepProgress = if (role == InlineLineRole.PAST) 1f else 0f
            return@LaunchedEffect
        }
        val span = (endMs - startMs).coerceAtLeast(350L).toFloat()
        var lastPos = positionProvider()
        while (true) {
            val pos = positionProvider()
            sweepProgress = ((pos - startMs) / span).coerceIn(0f, 1f)
            if (!isPlaying && pos == lastPos) {
                delay(120L)
            } else {
                lastPos = pos
                withFrameNanos { }
            }
        }
    }

    val blurEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        InlineLyricsBlurFactory.decal(targetBlurPx)
    } else {
        null
    }

    val textShadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.92f),
            offset = Offset(0f, 2f),
            blurRadius = 10f,
        )
    }
    val style = remember(fontSp, isActive) {
        TextStyle(
            fontFamily = JioHotstarFontFamily,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * 1.24f).sp,
            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
            letterSpacing = (-0.03).em,
            textAlign = TextAlign.Center,
            shadow = textShadow,
        )
    }
    var textLayout by remember(text, fontSp) { mutableStateOf<TextLayoutResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                renderEffect = blurEffect
            },
        contentAlignment = Alignment.Center,
    ) {
        if (isActive && karaokeEnabled && text.isNotEmpty()) {
            BasicText(
                text = text,
                style = style.copy(color = Color.White.copy(alpha = 0.56f)),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textLayout = it },
            )
            val layout = textLayout
            if (sweepProgress > 0.005f && layout != null && layout.lineCount > 0) {
                BasicText(
                    text = text,
                    style = style.copy(color = Color.White),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                        .drawWithContent {
                            val totalChars = text.length.coerceAtLeast(1)
                            val exactOffset = (sweepProgress * totalChars).coerceIn(0f, totalChars.toFloat())
                            val headIdx = exactOffset.toInt().coerceIn(0, totalChars - 1)
                            val headLine = layout.getLineForOffset(headIdx).coerceIn(0, layout.lineCount - 1)
                            val box = layout.getBoundingBox(headIdx)
                            val isRtl = layout.getBidiRunDirection(headIdx) == ResolvedTextDirection.Rtl
                            val charFrac = (exactOffset - headIdx.toFloat()).coerceIn(0f, 1f)
                            val headX = if (isRtl) {
                                box.right - (box.right - box.left) * charFrac
                            } else {
                                box.left + (box.right - box.left) * charFrac
                            }
                            val lineTop = layout.getLineTop(headLine)
                            val lineBottom = if (headLine + 1 < layout.lineCount) {
                                layout.getLineBottom(headLine)
                            } else {
                                size.height
                            }
                            if (headLine > 0) {
                                clipRect(0f, 0f, size.width, lineTop) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                            if (isRtl) {
                                clipRect(headX.coerceAtLeast(0f), lineTop, size.width, lineBottom) {
                                    this@drawWithContent.drawContent()
                                }
                            } else {
                                clipRect(0f, lineTop, headX.coerceAtMost(size.width), lineBottom) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        },
                )
            }
        } else {
            BasicText(
                text = text,
                style = style.copy(color = baseColor),
                maxLines = if (isActive) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun resolveActiveEndMs(current: LyricsLine, next: LyricsLine?): Long {
    if (next == null) return current.timeMs + 4_500L
    val gap = next.timeMs - (current.timeMs + INLINE_HOLD_BEFORE_INTERLUDE_MS)
    val cappedEnd = if (gap >= INLINE_INTERLUDE_MIN_GAP_MS) {
        current.timeMs + INLINE_HOLD_BEFORE_INTERLUDE_MS
    } else {
        next.timeMs
    }
    return cappedEnd.coerceAtLeast(current.timeMs + 400L)
}
