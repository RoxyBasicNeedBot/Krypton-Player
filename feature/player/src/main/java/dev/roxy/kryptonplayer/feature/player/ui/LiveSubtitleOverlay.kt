package dev.roxy.kryptonplayer.feature.player.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleCategory
import dev.roxy.kryptonplayer.core.data.modules.KryptonModuleEntry
import dev.roxy.kryptonplayer.core.data.modules.parseModuleHexArgb
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.feature.player.mpv.LiveSubtitleCue
import kotlin.math.abs
import kotlin.math.ceil

@Immutable
data class SubtitleAnimationConfig(
    val moduleId: String,
    val preset: String = "karaoke_wipe",
    val accentColor: Color = Color(0xFFF5C518),
    val sweepCenterOut: Boolean = false,
    val wordBounce: Boolean = true,
    val glowIntensity: Float = 0.65f,
    val transitionSpeedMs: Int = 220,
    val fontFamily: String = "sans_bold",
    val fontScale: Float = 1.05f,
    val alignLeft: Boolean = false,
    val linePosition: String = "bottom",
    val pillBackground: Boolean = true,
    val outlineWidth: Float = 2.0f,
    val shadowDepth: Float = 0.6f,
    val cornerDp: Float = 16f,
)

fun resolveSubtitleAnimationConfig(entry: KryptonModuleEntry?): SubtitleAnimationConfig? {
    if (entry == null || !entry.enabled || entry.category != KryptonModuleCategory.SUBTITLES) return null
    val values = entry.effectiveSettingValues()
    val accentHex = values["accent"] ?: entry.colors.accentHex ?: "#F5C518"
    val accentColor = parseModuleHexArgb(accentHex)?.let { Color(it) } ?: Color(0xFFF5C518)
    val wordBounceRaw = values["wordBounce"]?.trim()?.lowercase()
    val pillRaw = values["pillBackground"]?.trim()?.lowercase()
    return SubtitleAnimationConfig(
        moduleId = entry.id,
        preset = values["animPreset"]?.trim()?.lowercase().orEmpty().ifBlank { "karaoke_wipe" },
        accentColor = accentColor,
        sweepCenterOut = values["sweepDirection"].equals("center_out", ignoreCase = true),
        wordBounce = wordBounceRaw == null || wordBounceRaw in setOf("true", "1", "yes", "on"),
        glowIntensity = values["glowIntensity"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.65f,
        transitionSpeedMs = values["transitionSpeedMs"]?.toFloatOrNull()?.toInt()?.coerceIn(80, 600) ?: 220,
        fontFamily = values["fontFamily"]?.trim()?.lowercase().orEmpty().ifBlank { "sans_bold" },
        fontScale = values["fontScale"]?.toFloatOrNull()?.coerceIn(0.7f, 1.6f) ?: 1.05f,
        alignLeft = values["textAlign"].equals("left", ignoreCase = true),
        linePosition = values["linePosition"]?.trim()?.lowercase().orEmpty().ifBlank { "bottom" },
        pillBackground = pillRaw == null || pillRaw in setOf("true", "1", "yes", "on"),
        outlineWidth = values["outlineWidth"]?.toFloatOrNull()?.coerceIn(0f, 6f) ?: 2.0f,
        shadowDepth = values["shadowDepth"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0.6f,
        cornerDp = values["cardCorner"]?.toFloatOrNull()?.coerceIn(8f, 28f) ?: 16f,
    )
}

/**
 * Passive, zero-pointer-interception Compose overlay rendering karaoke & lyrics-style
 * animated subtitles whenever an active `SUBTITLES` module is enabled.
 */
@Composable
fun LiveSubtitleOverlay(
    cue: LiveSubtitleCue,
    config: SubtitleAnimationConfig,
    playerPreferences: PlayerPreferences,
    playerPosMs: Long,
    playbackSpeed: Float,
    isPlaying: Boolean,
    controlsVisible: Boolean,
    isInPip: Boolean,
    modifier: Modifier = Modifier,
) {
    val alignment = when (config.linePosition) {
        "center_karaoke" -> Alignment.Center
        else -> Alignment.BottomCenter
    }
    val targetBottomPadding = when {
        config.linePosition == "center_karaoke" -> 0.dp
        isInPip -> 12.dp
        controlsVisible -> 96.dp
        config.linePosition == "lower_third" -> 68.dp
        else -> 28.dp
    }
    val animatedBottom by animateDpAsState(
        targetValue = targetBottomPadding,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
        label = "live_sub_bottom",
    )

    // Anchor each playerPosMs sample with its capture wall-clock time so 60/120fps interpolation
    // never double-counts elapsed playback time or restarts the frame loop every 100 ms.
    var posAnchor by remember { mutableStateOf(playerPosMs to SystemClock.elapsedRealtime()) }
    LaunchedEffect(playerPosMs) {
        posAnchor = playerPosMs to SystemClock.elapsedRealtime()
    }
    val latestPosAnchor by rememberUpdatedState(posAnchor)
    val latestPlaybackSpeed by rememberUpdatedState(playbackSpeed)

    var progress by remember(cue.cueSeq) { mutableFloatStateOf(0f) }
    var fallbackElapsedMs by remember(cue.cueSeq) { mutableFloatStateOf(0f) }
    var lastFrameNanos by remember(cue.cueSeq) { mutableLongStateOf(0L) }
    val estimatedDurationMs = remember(cue.cueSeq, cue.text) {
        if (cue.startMs >= 0L && cue.endMs > cue.startMs) {
            (cue.endMs - cue.startMs).coerceAtLeast(350L)
        } else {
            (cue.text.length * 65L).coerceIn(1400L, 5500L)
        }
    }

    LaunchedEffect(cue.cueSeq, cue.text, cue.startMs, cue.endMs, isPlaying) {
        if (cue.text.isBlank()) {
            progress = 0f
            return@LaunchedEffect
        }
        val computeTimestampedProgress: (Long) -> Float = { nowWallMs ->
            val (anchorPos, anchorWall) = latestPosAnchor
            val livePos = if (isPlaying) {
                anchorPos + ((nowWallMs - anchorWall).coerceAtLeast(0L) * latestPlaybackSpeed).toLong()
            } else {
                anchorPos
            }
            ((livePos - cue.startMs).toFloat() / (cue.endMs - cue.startMs).toFloat()).coerceIn(0f, 1f)
        }
        val hasTimestamps = cue.startMs >= 0L && cue.endMs > cue.startMs
        if (hasTimestamps) {
            progress = computeTimestampedProgress(SystemClock.elapsedRealtime())
        } else {
            progress = (fallbackElapsedMs / estimatedDurationMs.toFloat()).coerceIn(0f, 1f)
        }
        if (!isPlaying) {
            lastFrameNanos = 0L
            return@LaunchedEffect
        }
        lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (hasTimestamps) {
                    progress = computeTimestampedProgress(SystemClock.elapsedRealtime())
                } else {
                    if (lastFrameNanos > 0L) {
                        val dtMs = ((frameNanos - lastFrameNanos) / 1_000_000f).coerceIn(0f, 100f)
                        fallbackElapsedMs = (fallbackElapsedMs + dtMs * latestPlaybackSpeed)
                            .coerceAtMost(estimatedDurationMs.toFloat())
                    }
                    lastFrameNanos = frameNanos
                    progress = (fallbackElapsedMs / estimatedDurationMs.toFloat()).coerceIn(0f, 1f)
                }
            }
            if (!hasTimestamps && progress >= 1f) break
        }
    }

    // Also update progress immediately if user scrubs while paused.
    LaunchedEffect(playerPosMs, isPlaying) {
        if (!isPlaying && cue.text.isNotBlank() && cue.startMs >= 0L && cue.endMs > cue.startMs) {
            progress = ((playerPosMs - cue.startMs).toFloat() / (cue.endMs - cue.startMs).toFloat()).coerceIn(0f, 1f)
        }
    }

    val fontFamily = when (config.fontFamily) {
        "mono_lyrics" -> FontFamily.Monospace
        "serif_classic" -> FontFamily.Serif
        else -> FontFamily.SansSerif
    }
    val fontWeight = when (config.fontFamily) {
        "display_clean" -> FontWeight.SemiBold
        else -> FontWeight.Bold
    }
    val baseSp = (playerPreferences.subtitleTextSize.toFloat().coerceIn(12f, 40f)) * config.fontScale
    val effectiveSp = (if (isInPip) baseSp * 0.62f else baseSp).coerceIn(11f, 44f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(bottom = animatedBottom),
        contentAlignment = alignment,
    ) {
        AnimatedContent(
            targetState = cue,
            contentKey = { it.cueSeq to it.text },
            transitionSpec = {
                val dur = config.transitionSpeedMs
                val enter = if (config.preset == "cinema_clean") {
                    fadeIn(tween(dur))
                } else {
                    fadeIn(tween(dur)) + slideInVertically(tween(dur)) { it / 4 }
                }
                val exitDur = (dur * 0.75f).toInt().coerceAtLeast(60)
                val exit = if (config.preset == "cinema_clean") {
                    fadeOut(tween(exitDur))
                } else {
                    fadeOut(tween(exitDur)) + slideOutVertically(tween(exitDur)) { -it / 5 }
                }
                enter togetherWith exit
            },
            label = "live_subtitle_cue",
        ) { activeCue ->
            if (activeCue.text.isBlank()) return@AnimatedContent

            val shadow = when {
                config.preset == "neon_glow" -> Shadow(
                    color = config.accentColor.copy(alpha = (0.35f + config.glowIntensity * 0.55f).coerceIn(0f, 1f)),
                    offset = Offset.Zero,
                    blurRadius = (6f + config.glowIntensity * 16f),
                )
                config.shadowDepth > 0.01f -> Shadow(
                    color = Color.Black.copy(alpha = (0.45f + config.shadowDepth * 0.50f).coerceIn(0f, 1f)),
                    offset = Offset(0f, 1.5f + config.shadowDepth * 2f),
                    blurRadius = 3f + config.outlineWidth * 1.8f + config.shadowDepth * 4f,
                )
                else -> null
            }

            val styledText = remember(activeCue.text, progress, config.preset, config.accentColor, config.sweepCenterOut, config.wordBounce, config.glowIntensity, effectiveSp) {
                buildAnimatedSubtitleText(
                    raw = activeCue.text,
                    progress = progress,
                    config = config,
                    baseSizeSp = effectiveSp,
                )
            }

            val pillShape = RoundedCornerShape(config.cornerDp.dp)
            Box(
                modifier = Modifier
                    .widthIn(max = 760.dp)
                    .then(
                        if (config.pillBackground) {
                            Modifier
                                .clip(pillShape)
                                .background(Color(0xB8090B10))
                                .border(
                                    width = 0.75.dp,
                                    color = if (config.preset == "neon_glow") {
                                        config.accentColor.copy(alpha = 0.34f * (0.4f + config.glowIntensity * 0.6f))
                                    } else {
                                        Color.White.copy(alpha = 0.14f)
                                    },
                                    shape = pillShape,
                                )
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        } else {
                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = styledText,
                    style = TextStyle(
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontSize = effectiveSp.sp,
                        lineHeight = (effectiveSp * 1.28f).sp,
                        color = Color.White,
                        shadow = shadow,
                        textAlign = if (config.alignLeft) TextAlign.Start else TextAlign.Center,
                    ),
                    modifier = if (config.alignLeft) Modifier.fillMaxWidth() else Modifier,
                )
            }
        }
    }
}

private val WORD_TOKEN_REGEX = Regex("""\S+|\s+""")

private fun buildAnimatedSubtitleText(
    raw: String,
    progress: Float,
    config: SubtitleAnimationConfig,
    baseSizeSp: Float,
) = buildAnnotatedString {
    val len = raw.length
    if (len == 0) return@buildAnnotatedString
    val p = progress.coerceIn(0f, 1f)
    val dimWhite = Color.White.copy(alpha = 0.56f)

    when (config.preset) {
        "karaoke_wipe", "neon_glow" -> {
            if (config.sweepCenterOut) {
                val center = (len - 1) / 2f
                val maxDist = center.coerceAtLeast(1f)
                for (i in 0 until len) {
                    val normDist = abs(i - center) / maxDist
                    val lit = normDist <= p
                    val edgeBoost = (1f - (abs(normDist - p) / 0.14f)).coerceIn(0f, 1f)
                    val color = if (lit) {
                        config.accentColor
                    } else if (config.preset == "neon_glow" && edgeBoost > 0f) {
                        Color.White.copy(alpha = 0.56f + 0.44f * edgeBoost)
                    } else {
                        dimWhite
                    }
                    withStyle(SpanStyle(color = color)) {
                        append(raw[i])
                    }
                }
            } else {
                val splitIdx = ceil(p * len).toInt().coerceIn(0, len)
                if (splitIdx > 0) {
                    withStyle(SpanStyle(color = config.accentColor)) {
                        append(raw.substring(0, splitIdx))
                    }
                }
                if (splitIdx < len) {
                    withStyle(SpanStyle(color = dimWhite)) {
                        append(raw.substring(splitIdx))
                    }
                }
            }
        }

        "word_pop" -> {
            val tokens = WORD_TOKEN_REGEX.findAll(raw).toList()
            val wordIndices = tokens.indices.filter { tokens[it].value.isNotBlank() }
            val activeWordOrdinal = if (wordIndices.isEmpty()) -1 else {
                (p * wordIndices.size).toInt().coerceIn(0, wordIndices.lastIndex)
            }
            val activeTokenIndex = wordIndices.getOrNull(activeWordOrdinal) ?: -1
            tokens.forEachIndexed { idx, match ->
                val chunk = match.value
                if (chunk.isBlank()) {
                    append(chunk)
                } else {
                    val wordOrdinal = wordIndices.indexOf(idx)
                    val isCurrent = idx == activeTokenIndex
                    val isPast = wordOrdinal in 0 until activeWordOrdinal
                    val style = when {
                        isCurrent -> SpanStyle(
                            color = config.accentColor,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (config.wordBounce) (baseSizeSp * 1.12f).sp else baseSizeSp.sp,
                        )
                        isPast -> SpanStyle(color = Color.White)
                        else -> SpanStyle(color = dimWhite)
                    }
                    withStyle(style) { append(chunk) }
                }
            }
        }

        "typewriter" -> {
            val visibleCount = ceil(p * len).toInt().coerceIn(1, len)
            withStyle(SpanStyle(color = Color.White)) {
                append(raw.substring(0, visibleCount))
            }
            if (visibleCount < len) {
                withStyle(SpanStyle(color = Color.Transparent)) {
                    append(raw.substring(visibleCount))
                }
            }
        }

        else -> {
            // fade_line & cinema_clean
            withStyle(SpanStyle(color = Color.White)) {
                append(raw)
            }
        }
    }
}
