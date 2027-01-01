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
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.graphics.Brush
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
import dev.roxy.kryptonplayer.core.model.LyricsConfig
import dev.roxy.kryptonplayer.core.model.LyricsInlinePosition
import dev.roxy.kryptonplayer.core.model.LyricsSecondaryMode
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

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
 * Side-aligned floating Mochi-style lyrics overlay rendered directly inside [PlayerContentFrame]
 * above `MPVView` and underneath `PlayerGestures` — defaults to bottom-left corner with 2 compact
 * lines (active original + romanized/translated subtitle directly underneath, matching Mochi Music
 * Video Mode), subtle corner radial shade, and zero gesture interception.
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
        lyricsData.lines.filter { it.text.isNotBlank() && !it.isBackground }
            .ifEmpty { lyricsData.lines.filter { it.text.isNotBlank() } }
    }
    if (!lyricsData.isSynced || nonBlankLines.isEmpty()) return

    val latestPos by rememberUpdatedState(playerPosMs)
    val latestPlaying by rememberUpdatedState(isPlaying)
    val latestSpeed by rememberUpdatedState(playbackSpeed)

    val trackKey = remember(lyricsData.providerId, lyricsData.trackName, lyricsData.lines.size, lyricsData.lines.firstOrNull()?.timeMs) {
        "${lyricsData.providerId}|${lyricsData.trackName}|${lyricsData.lines.size}|${lyricsData.lines.firstOrNull()?.timeMs}"
    }
    val clock = remember(trackKey) {
        LyricsPlaybackClock(
            positionMs = { latestPos },
            isPlaying = { latestPlaying },
            playbackSpeed = { latestSpeed },
        )
    }
    LaunchedEffect(playerPosMs, isPlaying, playbackSpeed) {
        clock.syncAnchor(playerPosMs, isPlaying, playbackSpeed)
    }

    val syncOffsetMs = playerPreferences.lyricsSyncOffset
        .coerceIn(LyricsConfig.MIN_OFFSET_MS, LyricsConfig.MAX_OFFSET_MS)
        .toLong()
    val livePosMsState = remember(trackKey) { mutableLongStateOf(playerPosMs + syncOffsetMs) }
    LaunchedEffect(trackKey, isPlaying, syncOffsetMs) {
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

    val position = LyricsInlinePosition.fromId(playerPreferences.lyricsInlinePosition)
    val lineCount = playerPreferences.lyricsInlineLineCount
        .coerceIn(LyricsConfig.MIN_INLINE_LINES, LyricsConfig.MAX_INLINE_LINES)
    val secondaryMode = LyricsSecondaryMode.fromId(playerPreferences.lyricsSecondaryMode)
    val romanizeAsMain = playerPreferences.lyricsRomanizeAsMain

    val boxAlignment = when (position) {
        LyricsInlinePosition.LEFT -> Alignment.BottomStart
        LyricsInlinePosition.CENTER -> Alignment.BottomCenter
        LyricsInlinePosition.RIGHT -> Alignment.BottomEnd
    }
    val colAlignment = when (position) {
        LyricsInlinePosition.LEFT -> Alignment.Start
        LyricsInlinePosition.CENTER -> Alignment.CenterHorizontally
        LyricsInlinePosition.RIGHT -> Alignment.End
    }
    val textAlign = when (position) {
        LyricsInlinePosition.LEFT -> TextAlign.Start
        LyricsInlinePosition.CENTER -> TextAlign.Center
        LyricsInlinePosition.RIGHT -> TextAlign.End
    }
    val transformOriginX = when (position) {
        LyricsInlinePosition.LEFT -> 0f
        LyricsInlinePosition.CENTER -> 0.5f
        LyricsInlinePosition.RIGHT -> 1f
    }

    val shadeCenterX by animateFloatAsState(
        targetValue = when (position) {
            LyricsInlinePosition.LEFT -> 0.14f
            LyricsInlinePosition.CENTER -> 0.50f
            LyricsInlinePosition.RIGHT -> 0.86f
        },
        animationSpec = tween(durationMillis = 520),
        label = "inlineLyricsShadeX",
    )

    val bottomClearance by animateDpAsState(
        targetValue = when {
            avoidBottomSubtitles && controlsVisible -> 152.dp
            avoidBottomSubtitles -> 88.dp
            controlsVisible -> 96.dp
            else -> 22.dp
        },
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 360f),
        label = "inlineLyricsBottom",
    )

    val activeFontSp = playerPreferences.lyricsTextSize.toFloat().coerceIn(14f, 32f)
    val lineSpacingFactor = playerPreferences.lyricsLineSpacing.coerceIn(1.0f, 1.8f)
    val karaokeEnabled = playerPreferences.lyricsMode != "PLAIN"
    val blurEnabled = playerPreferences.lyricsLineBlur
    val maxWidthDp = when (position) {
        LyricsInlinePosition.CENTER -> 680.dp
        else -> 460.dp
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Soft Mochi-style corner radial shade for legibility over bright frames (never dims whole video)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radiusX = size.width * 0.56f
            val radiusY = size.height * 0.44f
            val radius = maxOf(radiusX, radiusY).coerceAtLeast(1f)
            val center = Offset(size.width * shadeCenterX, size.height * 0.94f)
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Black.copy(alpha = 0.42f),
                        0.55f to Color.Black.copy(alpha = 0.16f),
                        1.0f to Color.Transparent,
                    ),
                    center = center,
                    radius = radius,
                ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp)
                .padding(bottom = bottomClearance),
            contentAlignment = boxAlignment,
        ) {
            AnimatedContent(
                targetState = focus,
                transitionSpec = {
                    (fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 4 }) togetherWith
                        (fadeOut(tween(170)) + slideOutVertically(tween(200)) { -it / 5 })
                },
                label = "inlineLyricsWindow",
                modifier = Modifier
                    .widthIn(max = maxWidthDp)
                    .fillMaxWidth(if (position == LyricsInlinePosition.CENTER) 0.92f else 0.72f),
            ) { target ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = colAlignment,
                    verticalArrangement = Arrangement.spacedBy(if (lineCount <= 2) 2.dp else 4.dp),
                ) {
                    when (target) {
                        is InlineLyricsFocus.Interlude -> {
                            LyricsInterludeRow(
                                startMs = target.startMs,
                                endMs = target.endMs,
                                active = true,
                                isPlaying = isPlaying,
                                positionProvider = { clock.currentMs() + syncOffsetMs },
                                horizontalAlignment = colAlignment,
                                modifier = Modifier.widthIn(max = 120.dp),
                            )
                            val peekCount = (lineCount - 1).coerceIn(0, 2)
                            for (offset in 0 until peekCount) {
                                val upcoming = nonBlankLines.getOrNull(target.nextLineIdx + offset) ?: continue
                                InlineFloatingLine(
                                    text = resolvePrimaryText(upcoming, secondaryMode, romanizeAsMain),
                                    role = if (offset == 0) InlineLineRole.UPCOMING_NEAR else InlineLineRole.UPCOMING_FAR,
                                    fontSp = activeFontSp,
                                    lineSpacingFactor = lineSpacingFactor,
                                    textAlign = textAlign,
                                    transformOriginX = transformOriginX,
                                    blurEnabled = blurEnabled,
                                    karaokeEnabled = false,
                                    startMs = upcoming.timeMs,
                                    endMs = upcoming.timeMs + 3_000L,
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

                            val secondaryLines = active?.let {
                                resolveSecondarySublines(it, secondaryMode, romanizeAsMain)
                            }.orEmpty()
                            val hasSecondary = secondaryLines.isNotEmpty()

                            // Show past line only in 3+ line mode
                            if (lineCount >= 3 && past != null) {
                                InlineFloatingLine(
                                    text = resolvePrimaryText(past, secondaryMode, romanizeAsMain),
                                    role = InlineLineRole.PAST,
                                    fontSp = activeFontSp,
                                    lineSpacingFactor = lineSpacingFactor,
                                    textAlign = textAlign,
                                    transformOriginX = transformOriginX,
                                    blurEnabled = blurEnabled,
                                    karaokeEnabled = false,
                                    startMs = past.timeMs,
                                    endMs = active?.timeMs ?: (past.timeMs + 3_000L),
                                    isPlaying = isPlaying,
                                    positionProvider = { clock.currentMs() + syncOffsetMs },
                                )
                            }

                            // Active line (always shown)
                            if (active != null) {
                                val activeEnd = resolveActiveEndMs(active, next1)
                                InlineFloatingLine(
                                    text = resolvePrimaryText(active, secondaryMode, romanizeAsMain),
                                    role = InlineLineRole.ACTIVE,
                                    fontSp = activeFontSp,
                                    lineSpacingFactor = lineSpacingFactor,
                                    textAlign = textAlign,
                                    transformOriginX = transformOriginX,
                                    blurEnabled = false,
                                    karaokeEnabled = karaokeEnabled,
                                    startMs = active.timeMs,
                                    endMs = activeEnd,
                                    isPlaying = isPlaying,
                                    positionProvider = { clock.currentMs() + syncOffsetMs },
                                )
                                // Secondary line(s) directly under the active lyric (matches screenshot!)
                                secondaryLines.forEach { subText ->
                                    InlineSecondaryLine(
                                        text = subText,
                                        mainFontSp = activeFontSp,
                                        textAlign = textAlign,
                                    )
                                }
                            }

                            // In 2-line mode, show next upcoming line only when no secondary subtitle occupies line 2
                            val showNext1 = next1 != null && (lineCount >= 3 || (lineCount == 2 && !hasSecondary))
                            if (showNext1 && next1 != null) {
                                InlineFloatingLine(
                                    text = resolvePrimaryText(next1, secondaryMode, romanizeAsMain),
                                    role = InlineLineRole.UPCOMING_NEAR,
                                    fontSp = activeFontSp,
                                    lineSpacingFactor = lineSpacingFactor,
                                    textAlign = textAlign,
                                    transformOriginX = transformOriginX,
                                    blurEnabled = blurEnabled,
                                    karaokeEnabled = false,
                                    startMs = next1.timeMs,
                                    endMs = next1.timeMs + 3_000L,
                                    isPlaying = isPlaying,
                                    positionProvider = { clock.currentMs() + syncOffsetMs },
                                )
                            }

                            if (lineCount >= 4 && next2 != null) {
                                InlineFloatingLine(
                                    text = resolvePrimaryText(next2, secondaryMode, romanizeAsMain),
                                    role = InlineLineRole.UPCOMING_FAR,
                                    fontSp = activeFontSp,
                                    lineSpacingFactor = lineSpacingFactor,
                                    textAlign = textAlign,
                                    transformOriginX = transformOriginX,
                                    blurEnabled = blurEnabled,
                                    karaokeEnabled = false,
                                    startMs = next2.timeMs,
                                    endMs = next2.timeMs + 3_000L,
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
}

private fun resolvePrimaryText(
    line: LyricsLine,
    mode: LyricsSecondaryMode,
    romanizeAsMain: Boolean,
): String {
    if (romanizeAsMain && (mode == LyricsSecondaryMode.ROMANIZE || mode == LyricsSecondaryMode.BOTH)) {
        val rm = line.romanizedText?.takeIf { it.isNotBlank() }
        if (rm != null) return rm
    }
    return line.text
}

private fun resolveSecondarySublines(
    line: LyricsLine,
    mode: LyricsSecondaryMode,
    romanizeAsMain: Boolean,
): List<String> = when (mode) {
    LyricsSecondaryMode.OFF -> emptyList()
    LyricsSecondaryMode.ROMANIZE -> {
        if (romanizeAsMain && !line.romanizedText.isNullOrBlank()) {
            listOf(line.text)
        } else {
            listOfNotNull(line.romanizedText?.takeIf { it.isNotBlank() && !it.equals(line.text, ignoreCase = true) })
        }
    }
    LyricsSecondaryMode.TRANSLATE -> {
        listOfNotNull(line.translatedText?.takeIf { it.isNotBlank() && !it.equals(line.text, ignoreCase = true) })
    }
    LyricsSecondaryMode.BOTH -> {
        buildList {
            val primaryIsRm = romanizeAsMain && !line.romanizedText.isNullOrBlank()
            if (primaryIsRm) {
                add(line.text)
            } else {
                line.romanizedText?.takeIf { it.isNotBlank() && !it.equals(line.text, ignoreCase = true) }?.let(::add)
            }
            line.translatedText?.takeIf {
                it.isNotBlank() &&
                    !it.equals(line.text, ignoreCase = true) &&
                    !it.equals(line.romanizedText, ignoreCase = true)
            }?.let(::add)
        }
    }
}

@Composable
private fun InlineSecondaryLine(
    text: String,
    mainFontSp: Float,
    textAlign: TextAlign,
) {
    val subFontSp = (mainFontSp * 0.62f).coerceIn(11f, 17f)
    val shadow = remember {
        Shadow(
            color = Color.Black.copy(alpha = 0.90f),
            offset = Offset(0f, 1.5f),
            blurRadius = 8f,
        )
    }
    BasicText(
        text = text,
        style = TextStyle(
            fontFamily = JioHotstarFontFamily,
            fontSize = subFontSp.sp,
            lineHeight = (subFontSp * 1.24f).sp,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.84f),
            letterSpacing = (-0.01).em,
            textAlign = textAlign,
            shadow = shadow,
        ),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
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
    lineSpacingFactor: Float,
    textAlign: TextAlign,
    transformOriginX: Float,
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
        InlineLineRole.UPCOMING_NEAR -> 0.56f
        InlineLineRole.PAST -> 0.38f
        InlineLineRole.UPCOMING_FAR -> 0.30f
    }
    val targetScale = when (role) {
        InlineLineRole.ACTIVE -> 1.0f
        InlineLineRole.UPCOMING_NEAR -> 0.86f
        InlineLineRole.PAST -> 0.82f
        InlineLineRole.UPCOMING_FAR -> 0.78f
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

    val alpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(240), label = "inlAlpha")
    val scale by animateFloatAsState(targetValue = targetScale, animationSpec = tween(240), label = "inlScale")
    val baseColor by animateColorAsState(
        targetValue = if (isActive) Color.White else Color.White.copy(alpha = 0.88f),
        animationSpec = tween(220),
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
    val style = remember(fontSp, lineSpacingFactor, isActive, textAlign) {
        TextStyle(
            fontFamily = JioHotstarFontFamily,
            fontSize = fontSp.sp,
            lineHeight = (fontSp * lineSpacingFactor.coerceIn(1.05f, 1.55f)).sp,
            fontWeight = if (isActive) FontWeight.ExtraBold else FontWeight.SemiBold,
            letterSpacing = (-0.025).em,
            textAlign = textAlign,
            shadow = textShadow,
        )
    }
    val boxAlign = when (textAlign) {
        TextAlign.Start -> Alignment.CenterStart
        TextAlign.End -> Alignment.CenterEnd
        else -> Alignment.Center
    }
    var textLayout by remember(text, fontSp, textAlign) { mutableStateOf<TextLayoutResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(transformOriginX, 0.5f)
                renderEffect = blurEffect
            },
        contentAlignment = boxAlign,
    ) {
        if (isActive && karaokeEnabled && text.isNotEmpty()) {
            BasicText(
                text = text,
                style = style.copy(color = Color.White.copy(alpha = 0.58f)),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { textLayout = it },
                modifier = Modifier.fillMaxWidth(),
            )
            val layout = textLayout
            if (sweepProgress > 0.005f && layout != null && layout.lineCount > 0) {
                BasicText(
                    text = text,
                    style = style.copy(color = Color.White),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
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
                modifier = Modifier.fillMaxWidth(),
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
