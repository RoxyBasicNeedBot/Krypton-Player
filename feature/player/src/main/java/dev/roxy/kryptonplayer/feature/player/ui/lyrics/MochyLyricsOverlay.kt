@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)
// Ported & adapted from Mochy Music's LyricsScreen.kt flagship overlay:
// https://github.com/realidkroo/Mochy-Music
package dev.roxy.kryptonplayer.feature.player.ui.lyrics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsLine
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsParser
import dev.roxy.kryptonplayer.core.data.lyrics.LyricsUiState
import dev.roxy.kryptonplayer.core.model.PlayerPreferences
import dev.roxy.kryptonplayer.core.ui.components.MochiActionBottomSheet
import dev.roxy.kryptonplayer.core.ui.components.MochiSwitch
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import dev.roxy.kryptonplayer.feature.player.PlayerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale
import kotlin.math.abs

private const val LINE_LEAD_IN_MS = 300L
private const val MIN_INTERLUDE_GAP_MS = 4_000L
private const val LINE_HOLD_BEFORE_INTERLUDE_MS = 2_500L
private const val IDLE_RECENTER_DELAY_MS = 3_500L
private const val IMMERSIVE_HIDE_DELAY_MS = 3_500L
private const val TOP_FADE_FRACTION = 0.10f
private const val BOTTOM_FADE_START = 0.62f

private data class PlaybackTickSnapshot(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val playbackSpeed: Float = 1f,
)

private sealed interface LyricDisplayRow {
    val key: String

    data class Interlude(
        override val key: String,
        val startMs: Long,
        val endMs: Long,
    ) : LyricDisplayRow

    data class Line(
        override val key: String,
        val lineIndex: Int,
        val timeMs: Long,
        val endMs: Long,
        val text: String,
    ) : LyricDisplayRow
}

@Composable
fun MochyLyricsOverlay(
    viewModel: PlayerViewModel,
    player: PlaybackController,
    videoTitle: String? = null,
    artist: String? = null,
    artworkUri: Uri? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val preferences by viewModel.playerPreferences.collectAsStateWithLifecycle()
    val playbackFlow = remember(player) {
        player.state.map { snap ->
            PlaybackTickSnapshot(
                positionMs = snap.currentPositionMs,
                durationMs = snap.durationMs.coerceAtLeast(0L),
                isPlaying = snap.isPlaying,
                playbackSpeed = snap.playbackSpeed,
            )
        }.distinctUntilChanged()
    }
    val playback by playbackFlow.collectAsStateWithLifecycle(initialValue = PlaybackTickSnapshot())
    val latestPlayback by rememberUpdatedState(playback)

    val clock = remember(player) {
        LyricsPlaybackClock(
            positionMs = { latestPlayback.positionMs },
            isPlaying = { latestPlayback.isPlaying },
            playbackSpeed = { latestPlayback.playbackSpeed },
        )
    }
    LaunchedEffect(playback.positionMs, playback.isPlaying, playback.playbackSpeed) {
        clock.syncAnchor(playback.positionMs, playback.isPlaying, playback.playbackSpeed)
    }

    val syncOffsetMs = preferences.lyricsSyncOffset.toLong()
    val livePosMsState = remember { mutableLongStateOf(playback.positionMs + syncOffsetMs) }
    LaunchedEffect(playback.isPlaying, syncOffsetMs) {
        var lastTick = latestPlayback.positionMs
        while (true) {
            livePosMsState.longValue = clock.currentMs() + syncOffsetMs
            if (!latestPlayback.isPlaying && latestPlayback.positionMs == lastTick) {
                delay(180L)
            } else {
                lastTick = latestPlayback.positionMs
                withFrameNanos { }
            }
        }
    }

    LaunchedEffect(videoTitle, artist) {
        if (lyricsState is LyricsUiState.Idle && !videoTitle.isNullOrBlank()) {
            viewModel.checkAndLoadLyrics(
                context = context,
                videoUri = player.state.value.currentItem?.uri,
                mediaTitle = videoTitle,
                artist = artist,
                mediaUri = player.state.value.currentItem?.uri?.toString(),
            )
        }
    }

    val lyricsData = (lyricsState as? LyricsUiState.Available)?.lyrics
    val karaokeEnabled = preferences.lyricsMode != "PLAIN"
    val nonBlankLines = remember(lyricsData) {
        lyricsData?.lines.orEmpty().filter { it.text.isNotBlank() }
    }
    val unsynced = lyricsData == null || !lyricsData.isSynced || nonBlankLines.isEmpty()

    val displayRows = remember(nonBlankLines, lyricsData?.plainLyrics, playback.durationMs, unsynced) {
        buildDisplayRows(nonBlankLines, lyricsData?.plainLyrics, playback.durationMs, unsynced)
    }

    // Read livePosMsState.longValue strictly inside derivedStateOf so the overlay only recomposes when active row changes
    val currentLineIdx by remember(nonBlankLines, unsynced) {
        derivedStateOf {
            if (unsynced || nonBlankLines.isEmpty()) -1
            else LyricsParser.findCurrentLineIndex(nonBlankLines, livePosMsState.longValue, leadMs = LINE_LEAD_IN_MS)
        }
    }
    val activeRowIdx by remember(displayRows, unsynced) {
        derivedStateOf {
            if (unsynced || displayRows.isEmpty()) return@derivedStateOf -1
            val pos = livePosMsState.longValue
            val interludeIdx = displayRows.indexOfFirst { row ->
                row is LyricDisplayRow.Interlude &&
                    pos >= row.startMs &&
                    pos < (row.endMs - LINE_LEAD_IN_MS)
            }
            if (interludeIdx >= 0) return@derivedStateOf interludeIdx
            val lineIdx = currentLineIdx
            displayRows.indexOfFirst { row -> row is LyricDisplayRow.Line && row.lineIndex == lineIdx }
        }
    }

    val listState = rememberLazyListState()
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var autoScrollCount by remember { mutableIntStateOf(0) }
    var followPlayback by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableStateOf(0f) }

    // Stagger loop starts only on idle->active transitions so prevNanos never resets per frame
    val stagger = remember { LyricsStaggerController() }
    LaunchedEffect(stagger.hasMotionState.value) {
        if (!stagger.hasMotionState.value) return@LaunchedEffect
        var prevNanos = 0L
        while (stagger.hasMotion()) {
            withFrameNanos { nanos ->
                val dt = if (prevNanos == 0L) 0.016f else (nanos - prevNanos) / 1_000_000_000f
                prevNanos = nanos
                stagger.step(dt)
            }
        }
    }

    val userScrolling by remember {
        derivedStateOf { isDragged || (listState.isScrollInProgress && autoScrollCount == 0) }
    }
    LaunchedEffect(userScrolling, showToolsSheet) {
        if (userScrolling) {
            followPlayback = false
            controlsVisible = true
            lastInteractionMs = System.currentTimeMillis()
            stagger.clear()
        } else if (!followPlayback && !showToolsSheet) {
            delay(IDLE_RECENTER_DELAY_MS)
            followPlayback = true
        }
    }

    // Re-trigger auto-hide once user finishes scrolling or closes tools/scrubber
    LaunchedEffect(controlsVisible, lastInteractionMs, showToolsSheet, isScrubbing, userScrolling, lyricsState) {
        if (!controlsVisible || showToolsSheet || isScrubbing || userScrolling || lyricsState !is LyricsUiState.Available) {
            return@LaunchedEffect
        }
        delay(IMMERSIVE_HIDE_DELAY_MS)
        if (!showToolsSheet && !isScrubbing && !userScrolling) {
            controlsVisible = false
        }
    }

    val mediaKey = "${player.state.value.currentItem?.uri}|$videoTitle"
    LaunchedEffect(mediaKey) {
        followPlayback = true
        controlsVisible = true
        stagger.clear()
        if (displayRows.isNotEmpty()) {
            listState.scrollToItem(0, 0)
        }
    }

    // Smooth 950ms eased auto-scroll holding the ScrollScope mutex directly (zero coroutine churn)
    LaunchedEffect(activeRowIdx, followPlayback, preferences.lyricsAutoScroll, displayRows.size) {
        if (!preferences.lyricsAutoScroll || !followPlayback || unsynced || activeRowIdx < 0 || activeRowIdx >= displayRows.size) {
            return@LaunchedEffect
        }
        autoScrollCount += 1
        try {
            stagger.setAnchor(activeRowIdx)
            val firstVisible = listState.firstVisibleItemIndex
            if (abs(activeRowIdx - firstVisible) > 8) {
                val staging = if (activeRowIdx > firstVisible) activeRowIdx - 4 else activeRowIdx + 4
                listState.scrollToItem(staging.coerceIn(0, displayRows.lastIndex), 0)
            }
            val visibleInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeRowIdx }
            if (visibleInfo != null) {
                val delta = visibleInfo.offset.toFloat()
                if (abs(delta) > 2f) {
                    listState.scroll {
                        var lastApplied = 0f
                        animate(
                            initialValue = 0f,
                            targetValue = delta,
                            animationSpec = tween(
                                durationMillis = LYRICS_RECENTER_DURATION_MS,
                                easing = LyricsSmoothRecenterEasing,
                            ),
                        ) { value, _ ->
                            val step = scrollBy(value - lastApplied)
                            lastApplied = value
                            if (abs(step) > 0.25f) {
                                listState.layoutInfo.visibleItemsInfo.forEach { item ->
                                    if (item.index > activeRowIdx) {
                                        stagger.holdBack(item.index, step)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                listState.animateScrollToItem(activeRowIdx, 0)
            }
        } finally {
            autoScrollCount = (autoScrollCount - 1).coerceAtLeast(0)
        }
    }

    val insets = WindowInsets.displayCutout.union(WindowInsets.systemBars).asPaddingValues()
    val fontSizeSp = remember(preferences.lyricsTextSize, isLandscape) {
        val base = preferences.lyricsTextSize.toFloat().coerceIn(18f, 36f)
        if (isLandscape) (base * 0.88f).coerceIn(20f, 30f) else (base * 1.18f).coerceIn(24f, 34f)
    }
    val chromeVisible = controlsVisible || showToolsSheet
    val tapRevealInteraction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = tapRevealInteraction,
                indication = null,
            ) {
                controlsVisible = !controlsVisible
                lastInteractionMs = System.currentTimeMillis()
            },
    ) {
        // Atmospheric translucent scrim keeping the live SurfaceView video subtly visible underneath
        if (artworkUri != null) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(96, 96)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.28f),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.72f),
                        0.45f to Color.Black.copy(alpha = 0.62f),
                        1f to Color.Black.copy(alpha = 0.86f),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(insets),
        ) {
            // Auto-hiding header (removed from composition when hidden so invisible buttons never capture taps)
            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(240)) + slideInVertically(initialOffsetY = { -it / 3 }),
                exit = fadeOut(tween(280)) + slideOutVertically(targetOffsetY = { -it / 3 }),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (artworkUri != null) {
                            AsyncImage(
                                model = ImageRequest.Builder(context).data(artworkUri).crossfade(true).build(),
                                contentDescription = "Close lyrics",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = "Close lyrics",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = lyricsData?.trackName?.takeIf { it.isNotBlank() }
                                ?: videoTitle?.takeIf { it.isNotBlank() }
                                ?: "Lyrics",
                            fontFamily = JioHotstarFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = 2500,
                                repeatDelayMillis = 2500,
                            ),
                        )
                        val subtitle = lyricsData?.artistName?.takeIf { it.isNotBlank() }
                            ?: artist?.takeIf { it.isNotBlank() }
                            ?: ""
                        if (subtitle.isNotBlank()) {
                            Text(
                                text = subtitle,
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = Color.White.copy(alpha = 0.62f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable {
                                controlsVisible = true
                                showToolsSheet = true
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Lyrics options",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // Full-screen lyrics viewport with Mochi vertical edge fade
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val viewportHeight = maxHeight
                val topPad = maxOf(viewportHeight * (if (isLandscape) 0.12f else 0.14f), 56.dp)
                val bottomPad = viewportHeight * 0.55f

                when (val state = lyricsState) {
                    is LyricsUiState.Searching -> {
                        LyricsLoadingDots(modifier = Modifier.align(Alignment.Center))
                    }

                    is LyricsUiState.Idle, is LyricsUiState.Error -> {
                        val message = (state as? LyricsUiState.Error)?.message ?: "No lyrics loaded yet"
                        Column(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = message,
                                fontFamily = JioHotstarFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .clickable { showToolsSheet = true }
                                    .padding(horizontal = 18.dp, vertical = 9.dp),
                            ) {
                                Text(
                                    text = "Search lyrics",
                                    fontFamily = JioHotstarFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = Color.Black,
                                )
                            }
                        }
                    }

                    is LyricsUiState.Available -> {
                        if (displayRows.isEmpty()) {
                            Text(
                                text = "Lyrics not available",
                                fontFamily = JioHotstarFontFamily,
                                fontSize = 15.sp,
                                color = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.align(Alignment.Center),
                            )
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.000f to Color.Transparent,
                                                0.004f to Color.Transparent,
                                                TOP_FADE_FRACTION to Color.Black,
                                                BOTTOM_FADE_START to Color.Black,
                                                0.996f to Color.Transparent,
                                                1.000f to Color.Transparent,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                                contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
                            ) {
                                itemsIndexed(displayRows, key = { _, row -> row.key }) { rowIdx, row ->
                                    when (row) {
                                        is LyricDisplayRow.Interlude -> {
                                            LyricsInterludeRow(
                                                startMs = row.startMs,
                                                endMs = row.endMs,
                                                active = rowIdx == activeRowIdx,
                                                isPlaying = playback.isPlaying,
                                                positionProvider = { clock.currentMs() + syncOffsetMs },
                                            )
                                        }

                                        is LyricDisplayRow.Line -> {
                                            val distance = if (activeRowIdx < 0) 0 else rowIdx - activeRowIdx
                                            val lineState = when {
                                                unsynced -> LyricLineState.ACTIVE
                                                activeRowIdx < 0 -> LyricLineState.DEFAULT
                                                rowIdx == activeRowIdx -> LyricLineState.ACTIVE
                                                rowIdx == activeRowIdx + 1 -> LyricLineState.UPCOMING
                                                rowIdx < activeRowIdx -> LyricLineState.PAST
                                                else -> LyricLineState.DEFAULT
                                            }
                                            val blurStage = when (abs(distance)) {
                                                0 -> 0
                                                1 -> 1
                                                else -> 2
                                            }
                                            LyricsGlowRow(
                                                text = row.text,
                                                startMs = row.timeMs,
                                                endMs = row.endMs,
                                                state = lineState,
                                                blurStage = blurStage,
                                                unsynced = unsynced,
                                                karaokeEnabled = karaokeEnabled,
                                                blurEnabled = preferences.lyricsLineBlur,
                                                holdSharp = !followPlayback || userScrolling,
                                                fontSizeSp = fontSizeSp,
                                                isPlaying = playback.isPlaying,
                                                positionProvider = { clock.currentMs() + syncOffsetMs },
                                                staggerLagProvider = {
                                                    stagger.tick.intValue
                                                    stagger.lagOf(rowIdx)
                                                },
                                                onClick = {
                                                    controlsVisible = true
                                                    lastInteractionMs = System.currentTimeMillis()
                                                    if (!unsynced && preferences.lyricsClickToSeek) {
                                                        val target = (row.timeMs - syncOffsetMs).coerceAtLeast(0L)
                                                        player.seekTo(target)
                                                        followPlayback = true
                                                        stagger.clear()
                                                    }
                                                },
                                                onLongClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    copyLineToClipboard(context, row.text)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Auto-hiding bottom transport (removed from composition when hidden so invisible slider never eats drags)
            val durationMs = playback.durationMs.coerceAtLeast(1L)
            val shownPosMs = if (isScrubbing) (scrubFraction * durationMs).toLong() else playback.positionMs
            val progressValue = if (isScrubbing) scrubFraction else (playback.positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)

            AnimatedVisibility(
                visible = chromeVisible,
                enter = fadeIn(tween(240)) + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut(tween(280)) + slideOutVertically(targetOffsetY = { it / 2 }),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Slider(
                        value = progressValue,
                        onValueChange = {
                            isScrubbing = true
                            scrubFraction = it
                            lastInteractionMs = System.currentTimeMillis()
                        },
                        onValueChangeFinished = {
                            player.seekTo((scrubFraction * durationMs).toLong())
                            isScrubbing = false
                            followPlayback = true
                            lastInteractionMs = System.currentTimeMillis()
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.24f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatTimeMs(shownPosMs),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                        Text(
                            text = formatTimeMs(durationMs),
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.65f),
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    player.seekTo((playback.positionMs - 10_000L).coerceAtLeast(0L))
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastRewind,
                                contentDescription = "Rewind 10s",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        Spacer(Modifier.width(20.dp))
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable {
                                    player.togglePlayPause()
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (playback.isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(28.dp),
                            )
                        }
                        Spacer(Modifier.width(20.dp))
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable {
                                    player.seekTo((playback.positionMs + 10_000L).coerceAtMost(durationMs))
                                    lastInteractionMs = System.currentTimeMillis()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FastForward,
                                contentDescription = "Forward 10s",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showToolsSheet) {
        LyricsToolsSheet(
            preferences = preferences,
            initialQuery = listOfNotNull(
                artist?.takeIf { it.isNotBlank() },
                videoTitle?.takeIf { it.isNotBlank() },
            ).joinToString(" - "),
            onSearch = { q ->
                viewModel.searchLyricsManually(q)
                showToolsSheet = false
            },
            onOffsetDelta = { delta -> viewModel.updateLyricsSyncOffset(delta) },
            onOffsetReset = { viewModel.resetLyricsSyncOffset() },
            onToggleKaraoke = { enabled ->
                viewModel.updatePlayerPreferences { it.copy(lyricsMode = if (enabled) "ENHANCED" else "PLAIN") }
            },
            onToggleBlur = { enabled ->
                viewModel.updatePlayerPreferences { it.copy(lyricsLineBlur = enabled) }
            },
            onRefresh = {
                viewModel.clearLyricsCache()
                val title = videoTitle.orEmpty()
                if (title.isNotBlank()) {
                    viewModel.checkAndLoadLyrics(
                        context = context,
                        videoUri = player.state.value.currentItem?.uri,
                        mediaTitle = title,
                        artist = artist,
                        mediaUri = player.state.value.currentItem?.uri?.toString(),
                    )
                }
                showToolsSheet = false
            },
            onDismiss = { showToolsSheet = false },
        )
    }
}

@Composable
private fun LyricsLoadingDots(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "lyricsLoad")
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(3) { idx ->
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 900, delayMillis = idx * 150, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "dot$idx",
            )
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .graphicsLayer {
                        alpha = 0.30f + 0.70f * phase
                        val s = 0.75f + 0.25f * phase
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
}

@Composable
private fun LyricsToolsSheet(
    preferences: PlayerPreferences,
    initialQuery: String,
    onSearch: (String) -> Unit,
    onOffsetDelta: (Int) -> Unit,
    onOffsetReset: () -> Unit,
    onToggleKaraoke: (Boolean) -> Unit,
    onToggleBlur: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onDismiss: () -> Unit,
) {
    var searchText by remember { mutableStateOf(initialQuery) }
    MochiActionBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Lyrics options",
                fontFamily = JioHotstarFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1F1F24))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.55f),
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 14.sp,
                        color = Color.White,
                    ),
                    cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { if (searchText.isNotBlank()) onSearch(searchText.trim()) }),
                    modifier = Modifier.weight(1f),
                )
                if (searchText.isNotBlank()) {
                    Text(
                        text = "Find",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = Color.Black,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onSearch(searchText.trim()) }
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF18181C))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Sync offset",
                        fontFamily = JioHotstarFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = Color.White,
                    )
                    Text(
                        text = "${preferences.lyricsSyncOffset} ms",
                        fontFamily = JioHotstarFontFamily,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.6f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OffsetChip("-250") { onOffsetDelta(-250) }
                    OffsetChip("-50") { onOffsetDelta(-50) }
                    OffsetChip("0") { onOffsetReset() }
                    OffsetChip("+50") { onOffsetDelta(50) }
                    OffsetChip("+250") { onOffsetDelta(250) }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Karaoke sweep",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                    color = Color.White,
                )
                MochiSwitch(
                    checked = preferences.lyricsMode != "PLAIN",
                    onCheckedChange = onToggleKaraoke,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Inactive line blur",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 14.sp,
                    color = Color.White,
                )
                MochiSwitch(
                    checked = preferences.lyricsLineBlur,
                    onCheckedChange = onToggleBlur,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF232328))
                    .clickable(onClick = onRefresh),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Refetch lyrics",
                    fontFamily = JioHotstarFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun OffsetChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF2A2A30))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            fontFamily = JioHotstarFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            color = Color.White,
        )
    }
}

private fun buildDisplayRows(
    lines: List<LyricsLine>,
    plainLyrics: String?,
    durationMs: Long,
    unsynced: Boolean,
): List<LyricDisplayRow> {
    if (unsynced) {
        val rawLines = plainLyrics.orEmpty()
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return rawLines.mapIndexed { idx, text ->
            LyricDisplayRow.Line(
                key = "plain_$idx",
                lineIndex = idx,
                timeMs = 0L,
                endMs = 0L,
                text = text,
            )
        }
    }
    val rows = ArrayList<LyricDisplayRow>(lines.size + 4)
    val firstStart = lines.firstOrNull()?.timeMs ?: 0L
    if (firstStart >= MIN_INTERLUDE_GAP_MS) {
        rows.add(LyricDisplayRow.Interlude("intro_0", 0L, firstStart))
    }
    lines.forEachIndexed { idx, line ->
        val nextLineStart = lines.getOrNull(idx + 1)?.timeMs
        val hasInterludeAfter = nextLineStart != null &&
            (nextLineStart - (line.timeMs + LINE_HOLD_BEFORE_INTERLUDE_MS)) >= MIN_INTERLUDE_GAP_MS
        val interludeStart = if (hasInterludeAfter) line.timeMs + LINE_HOLD_BEFORE_INTERLUDE_MS else null
        val naturalEnd = nextLineStart
            ?: if (durationMs > line.timeMs) minOf(durationMs, line.timeMs + 6_000L) else line.timeMs + 4_500L
        val lineEnd = (interludeStart ?: naturalEnd).coerceAtLeast(line.timeMs + 400L)
        rows.add(
            LyricDisplayRow.Line(
                key = "line_${idx}_${line.timeMs}",
                lineIndex = idx,
                timeMs = line.timeMs,
                endMs = lineEnd,
                text = line.text.trim(),
            ),
        )
        if (hasInterludeAfter && interludeStart != null && nextLineStart != null) {
            rows.add(
                LyricDisplayRow.Interlude(
                    key = "interlude_$idx",
                    startMs = interludeStart,
                    endMs = nextLineStart,
                ),
            )
        }
    }
    return rows
}

private fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val min = (totalSec % 3600L) / 60L
    val sec = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, min, sec)
    } else {
        String.format(Locale.US, "%d:%02d", min, sec)
    }
}

private fun copyLineToClipboard(context: Context, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Lyric", text))
        Toast.makeText(context, "Copied lyric line", Toast.LENGTH_SHORT).show()
    }
}
