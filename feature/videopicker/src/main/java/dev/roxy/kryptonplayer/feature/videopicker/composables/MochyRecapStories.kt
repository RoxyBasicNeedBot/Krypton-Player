/*
 * Monthly Rewind & 2026 Rewrap portrait story viewer adapted for Krypton Player
 * video history, styled after Mochy Music v10.4.0's recap & rewrap chrome.
 */
package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.components.MochyBetaBadge
import dev.roxy.kryptonplayer.core.ui.components.bouncyPress
import dev.roxy.kryptonplayer.core.ui.theme.JioHotstarFontFamily
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

internal enum class RecapStoryMode {
    MONTHLY,
    REWRAP_2026,
}

internal data class KryptonRecapStats(
    val mode: RecapStoryMode,
    val title: String,
    val subtitle: String,
    val totalWatchMs: Long,
    val videosWatchedCount: Int,
    val completedCount: Int,
    val topVideos: List<Video>,
    val topFolder: String,
    val topFolderCount: Int,
    val peakDayLabel: String,
    val rhythmLabel: String,
    val rhythmSubtitle: String,
    val isFallbackLibrary: Boolean,
) {
    val topVideo: Video? get() = topVideos.firstOrNull()
    val completionPercent: Int
        get() = if (videosWatchedCount <= 0) 0 else ((completedCount * 100f) / videosWatchedCount).toInt().coerceIn(0, 100)
}

internal fun computeKryptonRecapStats(
    videos: List<Video>,
    mode: RecapStoryMode,
): KryptonRecapStats {
    val nowCal = Calendar.getInstance()
    val currentMonth = nowCal.get(Calendar.MONTH)
    val currentYear = nowCal.get(Calendar.YEAR)
    val monthName = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date())

    val playedAll = videos.filter { it.lastPlayedAt != null || it.playbackPosition > 0L }
    val filteredByPeriod = playedAll.filter { v ->
        val dt = v.lastPlayedAt ?: return@filter false
        val c = Calendar.getInstance().apply { time = dt }
        when (mode) {
            RecapStoryMode.MONTHLY -> c.get(Calendar.YEAR) == currentYear && c.get(Calendar.MONTH) == currentMonth
            RecapStoryMode.REWRAP_2026 -> c.get(Calendar.YEAR) == 2026 || c.get(Calendar.YEAR) == currentYear
        }
    }

    val isFallback = filteredByPeriod.isEmpty()
    val pool = when {
        filteredByPeriod.isNotEmpty() -> filteredByPeriod
        playedAll.isNotEmpty() -> playedAll
        else -> videos
    }

    fun watchedMsOf(v: Video): Long {
        if (v.playbackPosition > 0L) return v.playbackPosition.coerceAtMost(v.duration.coerceAtLeast(v.playbackPosition))
        if (v.lastPlayedAt != null && v.duration > 0L) return (v.duration * 0.15f).toLong()
        return 0L
    }

    val totalMs = pool.sumOf(::watchedMsOf)
    val completed = pool.count { v -> v.duration > 0L && v.playbackPosition >= (v.duration * 0.85f).toLong() }

    val ranked = pool.sortedWith(
        compareByDescending<Video> { watchedMsOf(it) }
            .thenByDescending { it.lastPlayedAt?.time ?: 0L }
            .thenByDescending { it.duration },
    ).distinctBy { it.id }

    val folderGroups = pool.groupBy { folderLabel(it.parentPath) }
    val bestFolder = folderGroups.maxByOrNull { it.value.size }

    val dayCounts = IntArray(7)
    val hourBuckets = IntArray(4) // 0: Early Bird, 1: Afternoon, 2: Evening, 3: Night Owl
    pool.forEach { v ->
        val dt = v.lastPlayedAt ?: return@forEach
        val c = Calendar.getInstance().apply { time = dt }
        val dow = (c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
        dayCounts[dow]++
        val hr = c.get(Calendar.HOUR_OF_DAY)
        val bucket = when (hr) {
            in 5..11 -> 0
            in 12..16 -> 1
            in 17..21 -> 2
            else -> 3
        }
        hourBuckets[bucket]++
    }
    val dayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    val peakDowIdx = dayCounts.indices.maxByOrNull { dayCounts[it] } ?: 0
    val peakDay = if (dayCounts[peakDowIdx] > 0) dayNames[peakDowIdx] else "Any day"

    val peakBucket = hourBuckets.indices.maxByOrNull { hourBuckets[it] } ?: 2
    val (rhythmTitle, rhythmSub) = when {
        hourBuckets.sum() == 0 -> "Cinema Ready" to "Start watching to reveal your peak hours"
        peakBucket == 0 -> "Early Bird" to "Most sessions start in the morning (5 AM – 12 PM)"
        peakBucket == 1 -> "Matinee Fan" to "Most sessions happen in the afternoon (12 PM – 5 PM)"
        peakBucket == 2 -> "Prime Time" to "Most sessions happen in the evening (5 PM – 10 PM)"
        else -> "Night Owl" to "Most sessions happen late at night (10 PM – 5 AM)"
    }

    val title = when (mode) {
        RecapStoryMode.MONTHLY -> "$monthName Rewind"
        RecapStoryMode.REWRAP_2026 -> "2026 Rewrap"
    }
    val subtitle = when {
        isFallback && playedAll.isEmpty() -> "Preview from your ready library"
        isFallback -> "All-time highlights from your watch history"
        mode == RecapStoryMode.MONTHLY -> "Your $monthName watching story"
        else -> "Your year in cinema"
    }

    return KryptonRecapStats(
        mode = mode,
        title = title,
        subtitle = subtitle,
        totalWatchMs = totalMs,
        videosWatchedCount = if (playedAll.isEmpty()) 0 else pool.size,
        completedCount = completed,
        topVideos = ranked.take(5),
        topFolder = bestFolder?.key ?: "Library",
        topFolderCount = bestFolder?.value?.size ?: 0,
        peakDayLabel = peakDay,
        rhythmLabel = rhythmTitle,
        rhythmSubtitle = rhythmSub,
        isFallbackLibrary = isFallback,
    )
}

private fun folderLabel(parentPath: String): String {
    val clean = parentPath.trimEnd('/', '\\')
    return clean.substringAfterLast('/').substringAfterLast('\\').ifBlank { "Videos" }
}

private fun formatRecapDuration(ms: Long): String {
    val totalMins = (ms / 60_000L).coerceAtLeast(0L)
    val hrs = totalMins / 60L
    val mins = totalMins % 60L
    return when {
        hrs > 0L -> "${hrs}h ${mins}m"
        totalMins > 0L -> "${mins}m"
        else -> "< 1m"
    }
}

/**
 * Full-screen portrait story viewer for **Monthly Rewind** and **2026 Rewrap**.
 * Single-clock segmented progress bar, tap left/right to skip, hold to pause, swipe down to close.
 */
@Composable
internal fun MochyRecapStoryDialog(
    stats: KryptonRecapStats,
    onPlayVideo: (Video) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sceneCount = 6
    val sceneDurationMs = 5600
    var activeScene by remember { mutableIntStateOf(0) }
    var isPaused by remember { mutableStateOf(false) }
    val sceneProgress = remember { Animatable(0f) }
    val dragDismissY = remember { Animatable(0f) }
    var tintColor by remember { mutableStateOf(Color(0xFF282834)) }

    val topThumb = remember(stats.topVideo) {
        stats.topVideo?.let { it.artworkUri?.takeIf(String::isNotBlank) ?: it.uriString.takeIf(String::isNotBlank) ?: it.path }
    }
    LaunchedEffect(topThumb) {
        if (topThumb != null) {
            extractRecapAccent(context, topThumb)?.let { tintColor = it }
        }
    }

    LaunchedEffect(activeScene, isPaused) {
        if (isPaused) return@LaunchedEffect
        val remaining = (1f - sceneProgress.value).coerceIn(0f, 1f)
        if (remaining <= 0.001f) {
            sceneProgress.snapTo(0f)
        }
        val duration = (sceneDurationMs * if (remaining > 0.01f) remaining else 1f).toInt().coerceAtLeast(300)
        sceneProgress.animateTo(1f, tween(durationMillis = duration, easing = LinearEasing))
        if (activeScene < sceneCount - 1) {
            sceneProgress.snapTo(0f)
            activeScene += 1
        }
    }

    val goPrev: () -> Unit = {
        scope.launch {
            sceneProgress.snapTo(0f)
            activeScene = (activeScene - 1).coerceAtLeast(0)
        }
    }
    val goNext: () -> Unit = {
        scope.launch {
            if (activeScene < sceneCount - 1) {
                sceneProgress.snapTo(0f)
                activeScene += 1
            } else {
                onDismiss()
            }
        }
    }

    val shareText = remember(stats) {
        buildString {
            append("My Krypton Player ${stats.title}\n")
            append("• Watch time: ${formatRecapDuration(stats.totalWatchMs)}\n")
            append("• Videos watched: ${stats.videosWatchedCount} (${stats.completionPercent}% completed)\n")
            stats.topVideo?.let { append("• #1 Pick: ${it.displayName}\n") }
            append("• Top folder: ${stats.topFolder} • ${stats.rhythmLabel}\n")
            append("https://github.com/RoxyBasicNeedBot/Krypton-Player")
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler(onBack = onDismiss)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer {
                    val y = dragDismissY.value.coerceAtLeast(0f)
                    translationY = y
                    alpha = (1f - y / 900f).coerceIn(0.4f, 1f)
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragDismissY.value > 180f) {
                                onDismiss()
                            } else {
                                scope.launch { dragDismissY.animateTo(0f, tween(200)) }
                            }
                        },
                        onDragCancel = {
                            scope.launch { dragDismissY.animateTo(0f, tween(200)) }
                        },
                        onVerticalDrag = { _, dragAmount ->
                            val next = (dragDismissY.value + dragAmount).coerceAtLeast(0f)
                            scope.launch { dragDismissY.snapTo(next) }
                        },
                    )
                },
        ) {
            // Dynamic atmospheric tint wash extracted from #1 watched video thumbnail
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                tintColor.copy(alpha = 0.62f),
                                Color(0xFF0A0A0D),
                                Color.Black,
                            ),
                        ),
                    ),
            )

            // Tap zones behind interactive controls: left 35% prev, right 65% next, hold to pause
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(activeScene) {
                        detectTapGestures(
                            onPress = {
                                isPaused = true
                                tryAwaitRelease()
                                isPaused = false
                            },
                            onTap = { offset ->
                                if (offset.x < size.width * 0.35f) goPrev() else goNext()
                            },
                        )
                    },
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
            ) {
                // Segmented top progress bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    repeat(sceneCount) { idx ->
                        val frac = when {
                            idx < activeScene -> 1f
                            idx == activeScene -> sceneProgress.value.coerceIn(0f, 1f)
                            else -> 0f
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(frac)
                                    .clip(CircleShape)
                                    .background(Color.White),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Top header bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stats.title,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        if (stats.mode == RecapStoryMode.REWRAP_2026) {
                            MochyBetaBadge(
                                label = if (stats.isFallbackLibrary) "PREVIEW" else "2026",
                                color = Color(0xFFF5E27A),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .bouncyPress(0.9f)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close story",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                // Active animated scene
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = activeScene,
                        transitionSpec = {
                            (fadeIn(tween(260, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f))) +
                                scaleIn(initialScale = 0.94f, animationSpec = tween(280))) togetherWith
                                (fadeOut(tween(180)) + scaleOut(targetScale = 1.03f, animationSpec = tween(180)))
                        },
                        label = "recapScene",
                    ) { scene ->
                        when (scene) {
                            0 -> RecapIntroScene(stats)
                            1 -> RecapTimeScene(stats)
                            2 -> RecapTopPickScene(stats, onPlay = { v -> onDismiss(); onPlayVideo(v) })
                            3 -> RecapTopFiveScene(stats, onPlay = { v -> onDismiss(); onPlayVideo(v) })
                            4 -> RecapRhythmScene(stats)
                            else -> RecapSummaryScene(
                                stats = stats,
                                onShare = {
                                    runCatching {
                                        val send = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, shareText)
                                        }
                                        context.startActivity(Intent.createChooser(send, "Share ${stats.title}"))
                                    }
                                },
                                onCopy = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText(stats.title, shareText))
                                    Toast.makeText(context, "Recap copied", Toast.LENGTH_SHORT).show()
                                },
                                onPlayTop = {
                                    stats.topVideo?.let { v -> onDismiss(); onPlayVideo(v) }
                                },
                                onDone = onDismiss,
                            )
                        }
                    }
                }

                Text(
                    text = if (isPaused) "Paused" else "Tap edges to skip · Hold to pause · Swipe down to close",
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.45f),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun RecapIntroScene(stats: KryptonRecapStats) {
    val blank = remember { ColorPainter(Color(0xFF1F2026)) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        stats.topVideo?.let { top ->
            AsyncImage(
                model = top.artworkUri?.takeIf(String::isNotBlank) ?: top.uriString.takeIf(String::isNotBlank) ?: top.path,
                contentDescription = top.displayName,
                contentScale = ContentScale.Crop,
                placeholder = blank,
                error = blank,
                fallback = blank,
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .aspectRatio(16f / 10f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp)),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stats.title,
                fontFamily = JioHotstarFontFamily,
                fontSize = 42.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.6).sp,
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stats.subtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 15.sp,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RecapTimeScene(stats: KryptonRecapStats) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(30.dp))
            .background(Color(0xFF1C1C1E).copy(alpha = 0.88f))
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "TIME WATCHED",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            color = Color(0xFF8E8E93),
        )
        Text(
            text = formatRecapDuration(stats.totalWatchMs),
            fontFamily = JioHotstarFontFamily,
            fontSize = 54.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-2.0).sp,
            color = Color.White,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RecapMetricPill("${stats.videosWatchedCount} videos", Color(0xFF86EF7F))
            RecapMetricPill("${stats.completionPercent}% finished", Color(0xFFF5E27A))
        }
        if (stats.isFallbackLibrary) {
            Text(
                text = "Watch more videos this period to unlock live monthly & yearly totals.",
                fontFamily = JioHotstarFontFamily,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun RecapTopPickScene(
    stats: KryptonRecapStats,
    onPlay: (Video) -> Unit,
) {
    val blank = remember { ColorPainter(Color(0xFF1F2026)) }
    val top = stats.topVideo ?: run {
        RecapEmptyScene("No videos yet", "Play videos in Krypton Player to build your story.")
        return
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "#1 MOST WATCHED",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            color = Color(0xFFF5E27A),
        )
        AsyncImage(
            model = top.artworkUri?.takeIf(String::isNotBlank) ?: top.uriString.takeIf(String::isNotBlank) ?: top.path,
            contentDescription = top.displayName,
            contentScale = ContentScale.Crop,
            placeholder = blank,
            error = blank,
            fallback = blank,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 10f)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp)),
        )
        Text(
            text = top.displayName,
            fontFamily = JioHotstarFontFamily,
            fontSize = 24.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (top.formattedDuration.isNotBlank()) {
            Text(
                text = top.formattedDuration,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93),
            )
        }
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.White)
                .bouncyPress(0.95f)
                .clickable { onPlay(top) }
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = "Play now",
                fontFamily = JioHotstarFontFamily,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color.Black,
            )
        }
    }
}

@Composable
private fun RecapTopFiveScene(
    stats: KryptonRecapStats,
    onPlay: (Video) -> Unit,
) {
    val blank = remember { ColorPainter(Color(0xFF20222A)) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF1C1C1E).copy(alpha = 0.90f))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "TOP WATCHED",
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp,
            color = Color(0xFF8E8E93),
        )
        if (stats.topVideos.isEmpty()) {
            Text("No videos recorded yet.", color = Color(0xFF8E8E93), fontSize = 14.sp)
        } else {
            stats.topVideos.forEachIndexed { idx, video ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .bouncyPress(0.98f)
                        .clickable { onPlay(video) }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = String.format(Locale.US, "%02d", idx + 1),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (idx == 0) Color(0xFFF5E27A) else Color(0xFF8E8E93),
                    )
                    AsyncImage(
                        model = video.artworkUri?.takeIf(String::isNotBlank) ?: video.uriString.takeIf(String::isNotBlank) ?: video.path,
                        contentDescription = video.displayName,
                        contentScale = ContentScale.Crop,
                        placeholder = blank,
                        error = blank,
                        fallback = blank,
                        modifier = Modifier
                            .size(width = 62.dp, height = 40.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = video.displayName,
                            fontFamily = JioHotstarFontFamily,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (video.formattedDuration.isNotBlank()) {
                            Text(
                                text = video.formattedDuration,
                                fontSize = 11.sp,
                                color = Color(0xFF8E8E93),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapRhythmScene(stats: KryptonRecapStats) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF1C1C1E).copy(alpha = 0.90f))
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "YOUR RHYTHM",
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp,
                color = Color(0xFF86EF7F),
            )
            Text(
                text = stats.rhythmLabel,
                fontFamily = JioHotstarFontFamily,
                fontSize = 36.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.2).sp,
                color = Color.White,
            )
            Text(
                text = stats.rhythmSubtitle,
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.sp,
                color = Color(0xFF9A9A9A),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Peak day: ${stats.peakDayLabel}",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.85f),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF1C1C1E).copy(alpha = 0.90f))
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE5E5EA)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = Color(0xFF1C1C1E),
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "TOP FOLDER",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    letterSpacing = 1.sp,
                    color = Color(0xFF8E8E93),
                )
                Text(
                    text = stats.topFolder,
                    fontFamily = JioHotstarFontFamily,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${stats.topFolderCount} video${if (stats.topFolderCount == 1) "" else "s"}",
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93),
                )
            }
        }
    }
}

@Composable
private fun RecapSummaryScene(
    stats: KryptonRecapStats,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onPlayTop: () -> Unit,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Color(0xFF1C1C1E).copy(alpha = 0.92f))
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = stats.title,
            fontFamily = JioHotstarFontFamily,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-1.0).sp,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RecapMetricPill(formatRecapDuration(stats.totalWatchMs), Color.White)
            RecapMetricPill("${stats.videosWatchedCount} watched", Color(0xFF86EF7F))
            RecapMetricPill(stats.rhythmLabel, Color(0xFFF5E27A))
        }
        stats.topVideo?.let { top ->
            Text(
                text = "#1 · ${top.displayName}",
                fontFamily = JioHotstarFontFamily,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White.copy(alpha = 0.86f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .bouncyPress(0.95f)
                    .clickable(onClick = onShare),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.Share, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Share", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C2C2E))
                    .bouncyPress(0.95f)
                    .clickable(onClick = onCopy),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Copy", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (stats.topVideo != null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2C2C2E))
                        .bouncyPress(0.95f)
                        .clickable(onClick = onPlayTop),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("Play #1", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2C2C2E))
                    .bouncyPress(0.95f)
                    .clickable(onClick = onDone),
                contentAlignment = Alignment.Center,
            ) {
                Text("Done", color = Color.White.copy(alpha = 0.85f), fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
            }
        }
    }
}

@Composable
private fun RecapEmptyScene(title: String, subtitle: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Color(0xFF8E8E93), fontSize = 14.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RecapMetricPill(text: String, color: Color) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        color = color,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(color.copy(alpha = 0.14f))
            .border(0.75.dp, color.copy(alpha = 0.35f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private suspend fun extractRecapAccent(context: Context, data: String): Color? =
    extractDarkCoverTint(context, data)
