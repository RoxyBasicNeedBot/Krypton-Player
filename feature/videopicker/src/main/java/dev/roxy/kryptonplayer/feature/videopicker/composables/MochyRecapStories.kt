/*
 * Exact Mochy Music v10.4.0 yearly Rewrap story viewer & scenes adapted for Krypton Player (GPL-3.0):
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/screens/recap/RewarpStory.kt (fixed 401x874 portrait container, rotate overlay, hold-to-squeeze share)
 *   - ui/screens/recap/RewarpOpenScenes.kt (Intro year rows + white Rewrap band, SmallPart, Minutes odometer, Outro)
 *   - ui/screens/recap/RewarpArtistScenes.kt (floating bubble cloud, #1 folder handoff, zigzag Top 5 list)
 *   - ui/screens/recap/RewarpMusicScenes.kt (drifting deck zoom, Top video carousel, Rhythm reel + orbiting ring + stack)
 *   - ui/screens/recap/RecapStoryChrome.kt (segmented progress bar, Paused pill, gesture hint overlay)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

private const val RewrapPortraitAspect = 401f / 874f
private val RewrapMinPlayableHeight = 460.dp
private val RewrapRotateGray = Color(0xFF3A3A3C)

internal enum class RecapStoryMode {
    MONTHLY,
    REWRAP_2026,
}

internal data class RecapFolderStat(
    val name: String,
    val videoCount: Int,
    val totalWatchMs: Long,
    val coverModel: String?,
)

internal data class KryptonRecapStats(
    val mode: RecapStoryMode,
    val year: Int,
    val monthZeroBased: Int,
    val monthName: String,
    val title: String,
    val subtitle: String,
    val totalWatchMs: Long,
    val videosWatchedCount: Int,
    val completedCount: Int,
    val topVideos: List<Video>,
    val topFolders: List<RecapFolderStat>,
    val topFolder: String,
    val topFolderCount: Int,
    val peakDayLabel: String,
    val rhythmLabel: String,
    val rhythmSubtitle: String,
    val rhythmOptions: List<String>,
    val allCoverModels: List<String>,
    val isFallbackLibrary: Boolean,
) {
    val topVideo: Video? get() = topVideos.firstOrNull()
    val totalMinutes: Long get() = (totalWatchMs / 60_000L).coerceAtLeast(0L)
    val completionPercent: Int
        get() = if (videosWatchedCount <= 0) 0 else ((completedCount * 100f) / videosWatchedCount).toInt().coerceIn(0, 100)
}

private fun videoThumb(v: Video): String? =
    v.artworkUri?.takeIf(String::isNotBlank)
        ?: v.uriString.takeIf(String::isNotBlank)
        ?: v.path.takeIf(String::isNotBlank)

private fun folderLabel(parentPath: String): String {
    val clean = parentPath.trimEnd('/', '\\')
    return clean.substringAfterLast('/').substringAfterLast('\\').ifBlank { "Videos" }
}

internal fun computeKryptonRecapStats(
    videos: List<Video>,
    mode: RecapStoryMode,
): KryptonRecapStats {
    val nowCal = Calendar.getInstance()
    val currentMonth = nowCal.get(Calendar.MONTH)
    val currentYear = nowCal.get(Calendar.YEAR)
    val monthName = SimpleDateFormat("MMMM", Locale.getDefault()).format(Date())
    val targetYear = if (mode == RecapStoryMode.REWRAP_2026) 2026 else currentYear

    // Ignore untouched default Video.playbackPosition (200ms) when deciding watched status
    val playedAll = videos.filter { it.lastPlayedAt != null || it.playbackPosition > 1_000L }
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
        if (v.playbackPosition > 1_000L) return v.playbackPosition.coerceAtMost(v.duration.coerceAtLeast(v.playbackPosition))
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

    val folderStats = pool.groupBy { folderLabel(it.parentPath) }
        .map { (name, items) ->
            val topItem = items.maxByOrNull(::watchedMsOf) ?: items.first()
            RecapFolderStat(
                name = name,
                videoCount = items.size,
                totalWatchMs = items.sumOf(::watchedMsOf),
                coverModel = videoThumb(topItem),
            )
        }
        .sortedWith(compareByDescending<RecapFolderStat> { it.totalWatchMs }.thenByDescending { it.videoCount })

    val dayCounts = IntArray(7)
    val dayWatchMs = LongArray(7)
    val hourBuckets = IntArray(4) // 0: Early Bird, 1: Matinee, 2: Prime Time, 3: Night Owl
    pool.forEach { v ->
        val dt = v.lastPlayedAt ?: return@forEach
        val c = Calendar.getInstance().apply { time = dt }
        val dow = (c.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
        dayCounts[dow]++
        dayWatchMs[dow] += watchedMsOf(v)
        val bucket = when (c.get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> 0
            in 12..16 -> 1
            in 17..21 -> 2
            else -> 3
        }
        hourBuckets[bucket]++
    }
    val dayNames = listOf("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    val peakDowIdx = dayWatchMs.indices.maxByOrNull { if (dayWatchMs[it] > 0L) dayWatchMs[it] else dayCounts[it].toLong() } ?: 0
    val peakDay = if (dayCounts[peakDowIdx] > 0) dayNames[peakDowIdx] else "Cinema Day"

    val peakBucket = hourBuckets.indices.maxByOrNull { hourBuckets[it] } ?: 2
    val (rhythmTitle, rhythmSub) = when {
        hourBuckets.sum() == 0 -> "Cinema Ready" to "Start watching to reveal your peak hours"
        peakBucket == 0 -> "Early Bird" to "Morning viewer (5 AM – 12 PM)"
        peakBucket == 1 -> "Matinee Fan" to "Afternoon viewer (12 PM – 5 PM)"
        peakBucket == 2 -> "Prime Time" to "Evening viewer (5 PM – 10 PM)"
        else -> "Night Owl" to "Late-night viewer (10 PM – 5 AM)"
    }
    val allMoods = listOf(rhythmTitle, "Early Bird", "Matinee Fan", "Prime Time", "Night Owl", "Weekend Binger", "Marathoner")
        .distinct()

    val covers = ranked.mapNotNull(::videoThumb).ifEmpty { videos.mapNotNull(::videoThumb) }.distinct()
    val brandTitle = if (mode == RecapStoryMode.MONTHLY) "$monthName Rewind" else "2026 Rewrap"
    val sub = when {
        isFallback && playedAll.isEmpty() -> "Preview from your library"
        isFallback -> "All-time highlights from your history"
        mode == RecapStoryMode.MONTHLY -> "Your $monthName watching story"
        else -> "Your yearly rewrap is here"
    }

    return KryptonRecapStats(
        mode = mode,
        year = targetYear,
        monthZeroBased = currentMonth,
        monthName = monthName,
        title = brandTitle,
        subtitle = sub,
        totalWatchMs = totalMs,
        videosWatchedCount = if (playedAll.isEmpty()) pool.size else pool.size,
        completedCount = completed,
        topVideos = ranked.take(12),
        topFolders = folderStats.take(8),
        topFolder = folderStats.firstOrNull()?.name ?: "Library",
        topFolderCount = folderStats.firstOrNull()?.videoCount ?: 0,
        peakDayLabel = peakDay,
        rhythmLabel = rhythmTitle,
        rhythmSubtitle = rhythmSub,
        rhythmOptions = allMoods,
        allCoverModels = covers,
        isFallbackLibrary = isFallback,
    )
}

/**
 * Full-screen fixed 401:874 portrait story viewer ported faithfully from Mochy Music v10.4.0's `RewarpStory`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MochyRecapStoryDialog(
    stats: KryptonRecapStats,
    onPlayVideo: (Video) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val chapters = remember(stats) {
        buildList {
            add(RewrapChapter.INTRO)
            add(RewrapChapter.SMALL_PART)
            add(RewrapChapter.MINUTES)
            if (stats.topFolders.isNotEmpty()) {
                add(RewrapChapter.TOP_FOLDER)
                if (stats.topFolders.size >= 2) add(RewrapChapter.FOLDER_LIST)
            }
            if (stats.topVideos.isNotEmpty()) {
                add(RewrapChapter.VIDEOS)
                add(RewrapChapter.TOP_VIDEO)
            }
            add(RewrapChapter.RHYTHM)
            add(RewrapChapter.OUTRO)
        }
    }
    val timeline = remember(chapters) { RewrapTimeline(chapters) }
    val photos = remember { mutableStateMapOf<String, RewrapPhoto>() }

    // Preload streaked background thumbnails for smooth shader panning
    LaunchedEffect(stats.allCoverModels) {
        stats.allCoverModels.take(8).forEach { model ->
            if (model in photos) return@forEach
            launch {
                val bmp = loadRewrapStreakedPhoto(context, model) ?: return@launch
                photos[model] = RewrapPhoto(bmp, shownFrom = timeline.storySeconds)
            }
        }
    }

    val captureLayer = rememberGraphicsLayer()
    val chrome = remember { Animatable(0f) }
    val holdSqueeze = remember { Animatable(0f) }
    val hintAlpha = remember { Animatable(0f) }
    val pausedAlpha = remember { Animatable(0f) }
    val dragDismissY = remember { Animatable(0f) }
    var ready by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showYearCardSheet by remember { mutableStateOf(false) }
    var isExportingPhoto by remember { mutableStateOf(false) }

    val monthlyPalette = remember(stats.mode, stats.year, stats.monthZeroBased) {
        if (stats.mode == RecapStoryMode.MONTHLY) rewrapPaletteForMonth(stats.year, stats.monthZeroBased) else null
    }

    fun dismissHint() {
        if (!timeline.isHintOpen) return
        scope.launch {
            hintAlpha.animateTo(0f, tween(320, easing = RwAppleSmooth))
            timeline.isHintOpen = false
        }
    }

    fun openShare() {
        if (!ready || timeline.isShareOpen) return
        timeline.isShareOpen = true
        showShareSheet = true
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { holdSqueeze.animateTo(0f, tween(180, easing = RwAppleSmooth)) }
    }

    LaunchedEffect(timeline.isPaused) {
        pausedAlpha.animateTo(if (timeline.isPaused) 1f else 0f, tween(220, easing = RwAppleSmooth))
    }

    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        var lastNanos = -1L
        while (!timeline.finished) {
            withFrameNanos { nanos ->
                if (lastNanos >= 0L) timeline.step((nanos - lastNanos) / 1_000_000_000f)
                lastNanos = nanos
            }
        }
    }

    LaunchedEffect(timeline.finished) {
        if (timeline.finished) onDismiss()
    }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        ready = true
        launch { chrome.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
        timeline.isHintOpen = true
        launch { hintAlpha.animateTo(1f, tween(380, easing = RwAppleSmooth)) }
    }

    val shareText = remember(stats) {
        val mins = rwFormatNumber(stats.totalMinutes)
        buildString {
            append("My Krypton Player ${stats.title}\n")
            append("• Watch time: $mins minutes\n")
            append("• Videos watched: ${stats.videosWatchedCount}\n")
            stats.topVideo?.let { append("• #1 Pick: ${it.displayName}\n") }
            append("• Top folder: ${stats.topFolder} • ${stats.rhythmLabel}\n")
            append("https://github.com/RoxyBasicNeedBot/Krypton-Player")
        }
    }

    val hintShowing by remember { derivedStateOf { timeline.isHintOpen || hintAlpha.value > 0.005f } }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        BackHandler {
            when {
                showYearCardSheet -> showYearCardSheet = false
                showShareSheet -> { showShareSheet = false; timeline.isShareOpen = false }
                timeline.isHintOpen -> dismissHint()
                else -> onDismiss()
            }
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .graphicsLayer {
                    val y = dragDismissY.value.coerceAtLeast(0f)
                    translationY = y
                    alpha = (1f - y / 900f).coerceIn(0.42f, 1f)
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
                            if (!showShareSheet && !showYearCardSheet) {
                                val next = (dragDismissY.value + dragAmount).coerceAtLeast(0f)
                                scope.launch { dragDismissY.snapTo(next) }
                            }
                        },
                    )
                },
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                contentAlignment = Alignment.Center,
            ) {
                val tooShort = maxHeight < RewrapMinPlayableHeight
                LaunchedEffect(tooShort) { timeline.isTooShort = tooShort }

                if (tooShort) {
                    RewrapRotatePhoneOverlay()
                } else {
                    BoxWithConstraints(
                        modifier = Modifier
                            .aspectRatio(RewrapPortraitAspect, matchHeightConstraintsFirst = true)
                            .fillMaxSize()
                            .clip(RoundedCornerShape(18.dp)),
                    ) {
                        val widthPx = constraints.maxWidth.toFloat()
                        val heightPx = constraints.maxHeight.toFloat()
                        val mock = remember(widthPx, heightPx) { RewrapMock(widthPx, heightPx) }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val squeeze = holdSqueeze.value
                                    val scale = 1f - 0.035f * squeeze
                                    scaleX = scale
                                    scaleY = scale
                                    val cornerPx = squeeze * 18.dp.toPx()
                                    if (cornerPx > 0.5f) {
                                        shape = rwCachedCornerShape(cornerPx / scale.coerceAtLeast(0.1f))
                                        clip = true
                                    }
                                }
                                .rewrapStoryGestures(
                                    enabled = ready && !showShareSheet && !showYearCardSheet,
                                    timeline = timeline,
                                    width = widthPx,
                                    holdSqueeze = holdSqueeze,
                                    onHint = ::dismissHint,
                                    onHold = ::openShare,
                                    onHaptic = { haptics.performHapticFeedback(it) },
                                ),
                        ) {
                            // Layer captured for Photo export (no chrome bars/pills/hint)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .drawWithContent {
                                        captureLayer.record { this@drawWithContent.drawContent() }
                                        drawLayer(captureLayer)
                                    },
                            ) {
                                RewrapBackdrop(
                                    sky = { out ->
                                        rewrapSkyAt(
                                            stats = stats,
                                            chapters = timeline.chapters,
                                            starts = timeline.chapterStarts,
                                            t = timeline.storySeconds,
                                            photos = photos,
                                            monthlyPalette = monthlyPalette,
                                            out = out,
                                        )
                                    },
                                    photos = photos,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                RewrapChaptersHost(timeline = timeline, stats = stats, mock = mock)
                            }

                            // Top segmented progress bar (Mochy RecapProgressBar)
                            RewrapProgressBar(
                                segmentCount = timeline.chapters.size,
                                activeIndex = { timeline.currentIndex },
                                activeProgress = { timeline.progressOf(timeline.currentIndex) },
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(top = 14.dp, start = 14.dp, end = 14.dp)
                                    .graphicsLayer { alpha = chrome.value },
                            )

                            // Top-right close button (stays subtle & easy to reach)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 26.dp, end = 14.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.28f))
                                    .graphicsLayer { alpha = chrome.value }
                                    .clickable(onClick = onDismiss),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                    tint = Color.White.copy(alpha = 0.88f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            RewrapPausedPill(
                                alpha = { pausedAlpha.value },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 28.dp, end = 52.dp),
                            )

                            if (hintShowing) {
                                RewrapHintOverlay(
                                    alpha = { hintAlpha.value },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showShareSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                showShareSheet = false
                if (!showYearCardSheet) timeline.isShareOpen = false
            },
            sheetState = sheetState,
            containerColor = Color(0xFF141416),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp, vertical = 12.dp)
                    .padding(bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Share",
                    fontFamily = RewrapInterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    letterSpacing = (-0.03).em,
                    color = Color.White,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                RewrapShareRow(
                    icon = Icons.Rounded.Photo,
                    title = if (isExportingPhoto) "Saving photo…" else "Photo",
                    subtitle = "Crisp still image of this frame",
                    enabled = !isExportingPhoto,
                    onClick = {
                        isExportingPhoto = true
                        scope.launch {
                            val ok = runCatching {
                                exportRewrapLayerPng(context, captureLayer, "rewrap-${stats.year}")
                            }.getOrDefault(false)
                            Toast.makeText(
                                context,
                                if (ok) "Saved to gallery" else "Couldn't export right now",
                                Toast.LENGTH_SHORT,
                            ).show()
                            isExportingPhoto = false
                        }
                    },
                )
                RewrapShareRow(
                    icon = Icons.Rounded.Style,
                    title = "Your year card",
                    subtitle = "Top videos & folders in one picture",
                    onClick = {
                        showShareSheet = false
                        showYearCardSheet = true
                    },
                )
                RewrapShareRow(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Copy summary",
                    subtitle = "Paste anywhere as text",
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(stats.title, shareText))
                        Toast.makeText(context, "Copied summary", Toast.LENGTH_SHORT).show()
                        showShareSheet = false
                        timeline.isShareOpen = false
                    },
                )
                RewrapShareRow(
                    icon = Icons.Rounded.Share,
                    title = "Share text",
                    subtitle = "Send your ${stats.title} stats",
                    onClick = {
                        runCatching {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(send, "Share ${stats.title}"))
                        }
                        showShareSheet = false
                        timeline.isShareOpen = false
                    },
                )
                stats.topVideo?.let { top ->
                    RewrapShareRow(
                        icon = Icons.Rounded.PlayArrow,
                        title = "Play #1 video",
                        subtitle = top.displayName,
                        onClick = {
                            showShareSheet = false
                            timeline.isShareOpen = false
                            onDismiss()
                            onPlayVideo(top)
                        },
                    )
                }
            }
        }
    }

    if (showYearCardSheet) {
        MochyRewrapCardSheet(
            stats = stats,
            onDismiss = {
                showYearCardSheet = false
                timeline.isShareOpen = false
            },
        )
    }
}

@Composable
private fun RewrapShareRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1F1F24))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f)),
        ) {
            Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = RewrapInterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White,
            )
            Text(
                text = subtitle,
                fontFamily = RewrapInterFamily,
                fontSize = 12.5.sp,
                color = Color(0xFF8E8E93),
                maxLines = 1,
            )
        }
    }
}

// =================================================================================================
// Backdrop color transitions & panning streaked photos per chapter
// =================================================================================================

private fun rewrapSkyAt(
    stats: KryptonRecapStats,
    chapters: List<RewrapChapter>,
    starts: FloatArray,
    t: Float,
    photos: Map<String, RewrapPhoto>,
    monthlyPalette: RewrapFluidPalette?,
    out: RewrapSky,
) {
    fun toneFor(ch: RewrapChapter): RewrapTone =
        if (monthlyPalette != null) RewrapTones.fromFluid(monthlyPalette, brighten = ch == RewrapChapter.RHYTHM)
        else RewrapTones.of(ch)

    var index = 0
    for (i in chapters.indices) if (t >= starts[i] - 0.3f) index = i
    val tone = toneFor(chapters[index])
    val prev = if (index > 0) toneFor(chapters[index - 1]) else tone
    val blend = rwSmootherStep(rwSeg(t, starts[index] - 0.3f, starts[index] + 1.1f))
    writeSkyTone(prev, tone, if (index > 0) blend else 1f, out.tone)

    out.clearPhotos()
    val covers = stats.allCoverModels
    if (covers.isEmpty()) return
    for (i in (index - 1).coerceAtLeast(0)..(index + 1).coerceAtMost(chapters.lastIndex)) {
        val ch = chapters[i]
        val urls = when (ch) {
            RewrapChapter.TOP_FOLDER -> listOfNotNull(stats.topFolders.firstOrNull()?.coverModel ?: covers.first())
            RewrapChapter.TOP_VIDEO -> listOfNotNull(stats.topVideo?.let(::videoThumb) ?: covers.first())
            RewrapChapter.OUTRO -> covers.take(3)
            else -> continue
        }
        val enterAt = when (ch) {
            RewrapChapter.TOP_FOLDER -> 4.6f
            RewrapChapter.TOP_VIDEO -> 0.4f
            else -> 0.2f
        }
        val leaveAt = ch.durationSec - 0.5f
        val s = t - starts[i]
        if (s < enterAt) continue
        val hold = 3.2f
        val j = floor((s - enterAt) / hold).toInt().coerceIn(0, urls.lastIndex)
        val url = urls[j]
        val photo = photos[url] ?: continue
        val start = enterAt + j * hold
        val inT = rwSmoothSeg(s, start, start + 1.0f)
        val outT = rwMorphSeg(s, leaveAt, leaveAt + 1.0f)
        val shown = rwSmootherStep(rwSeg(t, photo.shownFrom, photo.shownFrom + 0.8f))
        val amount = inT * (1f - outT) * shown
        if (amount <= 0.003f) continue
        val life = rwSeg(s, start, leaveAt + 1.0f)
        val slide = rwLerp(0.06f, -0.06f, life) + 0.16f * (1f - inT) - 0.16f * outT
        val smear = 0.025f * (sin(PI.toFloat() * inT) + sin(PI.toFloat() * outT))
        out.offer(url, amount, slide, smear, starts[i] + start)
    }
    out.settle()
}

// =================================================================================================
// Story Chrome (RecapStoryChrome.kt)
// =================================================================================================

@Composable
private fun RewrapProgressBar(
    segmentCount: Int,
    activeIndex: () -> Int,
    activeProgress: () -> Float,
    modifier: Modifier = Modifier,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = modifier) {
        for (i in 0 until segmentCount.coerceAtLeast(1)) {
            Spacer(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .drawBehind {
                        val r = CornerRadius(size.height / 2f)
                        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = r)
                        val active = activeIndex()
                        val fill = when {
                            i < active -> 1f
                            i > active -> 0f
                            else -> activeProgress().coerceIn(0f, 1f)
                        }
                        if (fill > 0.002f) {
                            drawRoundRect(Color.White, size = Size(size.width * fill, size.height), cornerRadius = r)
                        }
                    },
            )
        }
    }
}

@Composable
private fun RewrapPausedPill(alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .graphicsLayer {
                val a = alpha()
                this.alpha = a
                val sc = 0.9f + 0.1f * a
                scaleX = sc; scaleY = sc
            }
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Text(
            text = "Paused",
            fontFamily = RewrapInterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = Color.White.copy(alpha = 0.92f),
        )
    }
}

@Composable
private fun RewrapHintOverlay(alpha: () -> Float, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer { this.alpha = alpha().coerceIn(0f, 1f) }
            .background(Color.Black.copy(alpha = 0.68f)),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(48.dp),
            modifier = Modifier.graphicsLayer {
                val a = alpha().coerceIn(0f, 1f)
                val sc = 0.94f + 0.06f * a
                scaleX = sc; scaleY = sc
                translationY = (1f - a) * 18.dp.toPx()
            },
        ) {
            RewrapHintRow("2xTap to pause")
            RewrapHintRow("Tap to force next")
            RewrapHintRow("hold to share")
        }
    }
}

@Composable
private fun RewrapHintRow(label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(
            imageVector = Icons.Rounded.TouchApp,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = label,
            fontFamily = RewrapInterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            color = Color.White.copy(alpha = 0.90f),
        )
    }
}

@Composable
private fun RewrapRotatePhoneOverlay() {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(RewrapRotateGray)
            .padding(horizontal = 28.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Rounded.ScreenRotation,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(34.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Please rotate your phone to view Rewrap",
                fontFamily = RewrapInterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                letterSpacing = (-0.01).em,
                color = Color.White.copy(alpha = 0.9f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

// =================================================================================================
// Gestures (tap 22% back / 78% next glide, double-tap pause, hold-to-squeeze share)
// =================================================================================================

private fun Modifier.rewrapStoryGestures(
    enabled: Boolean,
    timeline: RewrapTimeline,
    width: Float,
    holdSqueeze: Animatable<Float, AnimationVector1D>,
    onHint: () -> Unit,
    onHold: () -> Unit,
    onHaptic: (HapticFeedbackType) -> Unit,
): Modifier = this
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        val slop = viewConfiguration.touchSlop
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (timeline.isShareOpen || timeline.isHintOpen) return@awaitEachGesture
                val holdJob = launch {
                    delay(140L)
                    holdSqueeze.animateTo(1f, tween(260, easing = RwAppleSmooth))
                    val extra = (viewConfiguration.longPressTimeoutMillis - 400L).coerceAtLeast(0L)
                    if (extra > 0L) delay(extra)
                    if (!timeline.isShareOpen && !timeline.isHintOpen) onHold()
                }
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed || (change.position - down.position).getDistance() > slop) break
                }
                holdJob.cancel()
                if (holdSqueeze.value > 0.001f) {
                    launch { holdSqueeze.animateTo(0f, tween(200, easing = RwAppleSmooth)) }
                }
            }
        }
    }
    .pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectTapGestures(
            onTap = { offset ->
                when {
                    timeline.isHintOpen -> onHint()
                    timeline.isShareOpen -> Unit
                    offset.x < width * 0.22f -> if (timeline.tapPrevious()) onHaptic(HapticFeedbackType.TextHandleMove)
                    else -> if (timeline.tapNext()) onHaptic(HapticFeedbackType.TextHandleMove)
                }
            },
            onDoubleTap = {
                if (!timeline.isShareOpen && !timeline.isHintOpen) {
                    timeline.togglePause()
                    onHaptic(HapticFeedbackType.LongPress)
                }
            },
        )
    }

// =================================================================================================
// Chapters Host & All 9 Mochy Kinetic Scenes
// =================================================================================================

@Composable
private fun RewrapChaptersHost(
    timeline: RewrapTimeline,
    stats: KryptonRecapStats,
    mock: RewrapMock,
) {
    val range by remember(timeline) { derivedStateOf { timeline.mountedRange() } }
    val chapters = timeline.chapters
    val first = (range / 32).coerceIn(0, chapters.lastIndex)
    val last = (range % 32).coerceIn(first, chapters.lastIndex)
    for (index in first..last) {
        val chapter = chapters[index]
        val start = timeline.startOf(index)
        key(chapter) {
            Box(Modifier.fillMaxSize()) {
                val secs: () -> Float = { timeline.storySeconds - start }
                when (chapter) {
                    RewrapChapter.INTRO -> RwIntroScene(stats, mock, secs)
                    RewrapChapter.SMALL_PART -> RwSmallPartScene(mock, secs)
                    RewrapChapter.MINUTES -> RwMinutesScene(stats, mock, secs)
                    RewrapChapter.TOP_FOLDER -> RwTopFolderScene(stats, mock, secs)
                    RewrapChapter.FOLDER_LIST -> RwFolderListScene(stats, mock, secs)
                    RewrapChapter.VIDEOS -> RwVideosDeckScene(stats, mock, secs)
                    RewrapChapter.TOP_VIDEO -> RwTopVideoScene(stats, mock, secs)
                    RewrapChapter.RHYTHM -> RwRhythmReelScene(stats, mock, secs)
                    RewrapChapter.OUTRO -> RwOutroScene(stats, mock, secs)
                }
            }
        }
    }
}

// --- 1. INTRO: Krypton mark + "Rewrap" + giant "2026" -> 4 sliding rows + white "Rewrap" band ---
private class RwYearRow(val baseline: Float, val alpha: Float, val start: Float, val speed: Float, val gap: Float, val gap2: Float)

private fun rwYearRows(year: Int): List<RwYearRow> {
    val rng = Random(year * 7919L)
    fun pace(base: Float) = base * (0.9f + rng.nextFloat() * 0.2f)
    return listOf(
        RwYearRow(252f, 1.00f, 6.5f, pace(58f), 58f, 40f),
        RwYearRow(376f, 0.84f, 6.1f, pace(84f), 40f, 30f),
        RwYearRow(491f, 0.64f, 5.9f, pace(100f), 70f, 26f),
        RwYearRow(616f, 0.44f, 6.0f, pace(118f), 24f, 64f),
    )
}

private fun rwRowSlide(row: RwYearRow, s: Float): Float {
    val u = (s - row.start).coerceAtLeast(0f)
    val cruise = row.speed * (u - (1f - exp(-2.2f * u)) / 2.2f)
    return cruise + 640f * rwOutAt(s, 12.5f, 1.7f)
}

private fun rwRowBlur(row: RwYearRow, s: Float): Float {
    val u = (s - row.start).coerceAtLeast(0f)
    val cruise = row.speed * (1f - exp(-2.2f * u)) / 30f
    return cruise + sin(PI.toFloat() * rwSeg(s, 12.5f, 14.2f)) * 16f
}

@Composable
private fun RwIntroScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val brandWord = if (stats.mode == RecapStoryMode.MONTHLY) "Rewind" else "Rewrap"
    val heroText = if (stats.mode == RecapStoryMode.MONTHLY) stats.monthName.take(3).uppercase(Locale.getDefault()) else stats.year.toString()
    val yearStyle = m.type(130f, density)
    val measurer = rememberTextMeasurer()
    val yearWidth = remember(heroText, yearStyle, m) {
        measurer.measure(heroText, yearStyle, softWrap = false, maxLines = 1).size.width / m.s(1f)
    }
    val rows = remember(stats.year) { rwYearRows(stats.year) }
    val covers = stats.allCoverModels
    val coverShape = rwCachedCornerShape(m.s(20f))
    val d = RewrapChapter.INTRO.durationSec

    Icon(
        painter = painterResource(id = CoreUiR.drawable.ic_launcher_monochrome),
        contentDescription = null,
        tint = Color.White.copy(alpha = 0.62f),
        modifier = Modifier
            .rwPlaceOrigin()
            .graphicsLayer {
                val s = seconds()
                val e = rwInAt(s, 0.1f)
                val l = rwOutAt(s, 4.95f, 0.8f)
                if (!rwShowing(e * (1f - l))) return@graphicsLayer
                translationX = m.x(33f)
                translationY = m.y(481f + (1f - e) * 40f + l * 70f)
                rwBlurAlong(0f, (1f - e) * 14f + l * 14f)
            }
            .requiredSize(m.dp(76f, density), m.dp(83f, density)),
    )
    RwText(brandWord, m.type(62f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = rwInAt(s, 0.2f)
        val l = rwOutAt(s, 5.05f, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(37f)
        translationY = m.y(648f + (1f - e) * 40f + l * 70f)
        rwBlurAlong(0f, (1f - e) * 14f + l * 14f)
    }

    for (i in rows.indices.reversed()) {
        val row = rows[i]
        val fanAt = 5.45f + 0.12f * i
        fun baselineAt(s: Float): Float =
            if (i == 0) rwLerp(777f, row.baseline, rwMoveAt(s, 5.0f, 1.1f))
            else rwLerp(rows[0].baseline, row.baseline, rwMoveAt(s, fanAt, 0.9f))
        fun leftAt(s: Float): Float =
            (if (i == 0) rwLerp(36f, 118f, rwMoveAt(s, 5.0f, 1.1f)) else 118f) - rwRowSlide(row, s)

        for (j in 0 until 2) {
            val url = covers.getOrNull((i * 2 + j) % covers.size.coerceAtLeast(1))
            RwArt(url, m, density, 98f, coverShape, RwArtStream) {
                val s = seconds()
                val shown = if (i == 0) rwSeg(rwMoveAt(s, 5.0f, 1.1f), 0.95f, 1f) else rwInAt(s, fanAt, 0.6f)
                val x = leftAt(s) + yearWidth + row.gap + j * (98f + row.gap2)
                if (!rwShowing(if (x > 410f || x < -108f) 0f else shown * (1f - rwSeg(s, 14.0f, 14.8f)))) return@RwArt
                translationX = m.x(x)
                translationY = m.y(baselineAt(s) - 100f)
                rwBlurAlong(rwRowBlur(row, s), 0f)
            }
        }
        RwText(heroText, yearStyle.copy(color = Color.White.copy(alpha = row.alpha))) {
            val s = seconds()
            val shown = if (i == 0) rwInAt(s, 0.3f, 1.0f) else rwInAt(s, fanAt, 0.6f)
            val x = leftAt(s)
            if (!rwShowing(if (x < -yearWidth - 10f) 0f else shown * (1f - rwSeg(s, 14.0f, 14.8f)))) return@RwText
            translationX = m.x(x)
            translationY = m.y(baselineAt(s) + if (i == 0) (1f - shown) * 44f else 0f)
            val fly = if (i == 0) sin(PI.toFloat() * rwMoveAt(s, 5.0f, 1.1f)) * 12f else sin(PI.toFloat() * rwMoveAt(s, fanAt, 0.9f)) * 8f
            rwBlurAlong(rwRowBlur(row, s), if (i == 0) (1f - shown) * 14f else 0f, fly)
        }
    }

    // White rising band with giant sweeping grey "Rewrap"
    Box(
        modifier = Modifier
            .rwPlaceOrigin()
            .graphicsLayer {
                val s = seconds()
                val raised = rwMoveAt(s, 5.6f, 0.9f) * (1f - rwMoveAt(s, 8.7f, 0.9f))
                if (!rwShowing(if (raised > 0.001f) 1f else 0f)) return@graphicsLayer
                translationY = m.y(874f - 222f * raised)
            }
            .fillMaxWidth()
            .height(with(density) { m.y(230f).toDp() })
            .background(Color.White),
    ) {
        RwText(brandWord, m.type(234f, density, color = Color(0xFF8C8C8C))) {
            val s = seconds()
            translationX = m.x(30f - 440f * rwSeg(s, 5.6f, 9.6f))
            translationY = m.y(198f)
        }
    }

    RwText(
        if (stats.mode == RecapStoryMode.MONTHLY) "A month can hold a\nlot of stories" else "A year can have a\nlot of stories",
        m.type(31f, density, lineHeight = 1.29f),
    ) {
        val s = seconds()
        val e = rwInAt(s, 9.6f)
        val l = rwOutAt(s, d, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(43f)
        translationY = m.y(769f + (1f - e) * 34f - l * 44f)
        rwBlurAlong(0f, (1f - e) * 12f + l * 12f)
    }
}

// --- 2. SMALL_PART ---
@Composable
private fun RwSmallPartScene(m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewrapChapter.SMALL_PART.durationSec
    RwText("and this is", m.type(32f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = rwInAt(s, 0.15f, 1.1f)
        val l = rwOutAt(s, d, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(362f) - size.width + m.s(140f) * (1f - e) - m.s(220f) * l
        translationY = m.y(168f)
        rwBlurAlong((1f - e) * 14f + l * 16f, 0f)
    }
    RwText("a small part\nof them", m.type(64f, density, align = TextAlign.End)) {
        val s = seconds()
        val e = rwInAt(s, 0.28f, 1.1f)
        val l = rwOutAt(s, d + 0.06f, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(372f) - size.width + m.s(160f) * (1f - e) - m.s(240f) * l
        translationY = m.y(232f)
        rwBlurAlong((1f - e) * 16f + l * 18f, 0f)
    }
}

// --- 3. MINUTES: giant sweeping "MINUTES" + rolling odometer + biggest day ---
@Composable
private fun RwMinutesScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val minutes = remember(stats.totalMinutes) { rwFormatNumber(stats.totalMinutes) }
    val numberStyle = m.type(116f, density)
    val measurer = rememberTextMeasurer()
    val numberBaseline = remember(minutes, numberStyle) {
        measurer.measure(minutes, numberStyle.copy(fontFeatureSettings = "tnum"), softWrap = false, maxLines = 1).firstBaseline
    }
    val d = RewrapChapter.MINUTES.durationSec

    RwText("MINUTES", m.type(200f, density, alpha = 0.82f)) {
        val s = seconds()
        val e = rwInAt(s, 0.15f, 1.3f)
        val sweep = rwMoveAt(s, 3.0f, 2.3f)
        if (!rwShowing(if (sweep >= 0.999f) 0f else e)) return@RwText
        translationX = m.x(62f) + m.s(520f) * (1f - e) - (size.width + m.s(140f)) * sweep
        translationY = m.y(771f)
        rwBlurAlong((1f - e) * 18f + sin(PI.toFloat() * sweep) * 22f, 0f)
    }

    RwOdometerText(
        text = minutes,
        style = numberStyle,
        progress = { rwSeg(seconds(), 0.2f, 1.9f) },
        modifier = Modifier
            .rwPlaceOrigin()
            .graphicsLayer {
                val s = seconds()
                val e = rwInAt(s, 0.1f, 1.3f)
                val l = rwOutAt(s, 3.7f, 1.3f)
                if (!rwShowing(if (l >= 0.999f) 0f else e)) return@graphicsLayer
                translationX = m.x(39f) + m.s(420f) * (1f - e) - (size.width + m.s(100f)) * l
                translationY = m.y(591f) - numberBaseline
                rwBlurAlong((1f - e) * 16f + sin(PI.toFloat() * l) * 18f, 0f)
            },
    )

    fun dockX(s: Float): Float = rwLerp(158f, 41f, rwMoveAt(s, 4.8f, 1.2f)) + 90f * (1f - rwInAt(s, 3.5f))
    fun dockBlur(s: Float): Float = (1f - rwInAt(s, 3.5f)) * 12f + sin(PI.toFloat() * rwMoveAt(s, 4.8f, 1.2f)) * 10f

    RwText("My minutes", m.type(31f, density, alpha = RwSoft)) {
        val s = seconds()
        val l = rwOutAt(s, d, 0.8f)
        if (!rwShowing(rwInAt(s, 3.5f) * (1f - l))) return@RwText
        translationX = m.x(dockX(s))
        translationY = m.y(168f - l * 36f)
        rwBlurAlong(dockBlur(s), l * 12f)
    }
    RwText(minutes, m.type(65f, density)) {
        val s = seconds()
        val l = rwOutAt(s, d + 0.05f, 0.8f)
        if (!rwShowing(rwInAt(s, 3.6f) * (1f - l))) return@RwText
        translationX = m.x(dockX(s - 0.1f))
        translationY = m.y(233f - l * 36f)
        rwBlurAlong(dockBlur(s - 0.1f), l * 12f)
    }

    RwText(
        text = stats.peakDayLabel,
        style = m.type(96f, density, align = TextAlign.End),
        width = m.dp(330f, density),
        minSize = m.sp(52f, density),
    ) {
        val s = seconds()
        val e = rwInAt(s, 5.9f, 1.1f)
        val l = rwOutAt(s, d, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(353f) - size.width
        translationY = m.y(706f + (1f - e) * 56f + l * 70f)
        rwBlurAlong(0f, (1f - e) * 14f + l * 14f)
    }
    RwText("my biggest\nwatching day", m.type(31f, density, alpha = RwSoft, lineHeight = 1.06f, align = TextAlign.End)) {
        val s = seconds()
        val e = rwInAt(s, 6.05f, 1.1f)
        val l = rwOutAt(s, d + 0.05f, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(360f) - size.width
        translationY = m.y(760f + (1f - e) * 56f + l * 70f)
        rwBlurAlong(0f, (1f - e) * 14f + l * 14f)
    }
}

// --- 4. TOP_FOLDER (Mochy RewarpArtistScene): rising bubble cloud + #1 circle ---
private val RwBubbleSpots = arrayOf(
    floatArrayOf(195f, 22f, 181f), floatArrayOf(40f, 287f, 155f), floatArrayOf(207f, 352f, 181f),
    floatArrayOf(63f, 473f, 155f), floatArrayOf(233f, 643f, 155f), floatArrayOf(55f, 762f, 181f),
)
private val RwFarBubbleSpots = arrayOf(
    floatArrayOf(300f, 120f, 92f, 9f), floatArrayOf(118f, 196f, 78f, 11f), floatArrayOf(318f, 470f, 104f, 8f),
    floatArrayOf(8f, 560f, 86f, 10f), floatArrayOf(172f, 690f, 96f, 9f), floatArrayOf(304f, 820f, 80f, 11f),
    floatArrayOf(150f, 40f, 70f, 12f),
)
private const val RwHeroCircleX = 156f
private const val RwHeroCircleY = 337f
private const val RwHeroCircle = 208f
private const val RwListX = 35f
private const val RwListCircle = 90f
private val RwListTops = floatArrayOf(198f, 302f, 410f, 518f, 630f)
private val RwListZig = floatArrayOf(31f, 143f, 23f, 156f, 26f)
private val RwListStretch = floatArrayOf(-46f, -22f, 6f, 61f, 109f)

@Composable
private fun RwTopFolderScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val hero = stats.topFolders.firstOrNull() ?: return
    val density = LocalDensity.current
    val d = RewrapChapter.TOP_FOLDER.durationSec
    val handsOff = stats.topFolders.size >= 2
    val mins = remember(hero.totalWatchMs) { (hero.totalWatchMs / 60_000L).toInt() }
    val bubbles = stats.allCoverModels

    for (k in RwFarBubbleSpots.indices) {
        val spot = RwFarBubbleSpots[k]
        RwArt(bubbles.getOrNull((RwBubbleSpots.size + k) % bubbles.size.coerceAtLeast(1)), m, density, spot[2], CircleShape, RwArtStream) {
            val s = seconds()
            val appear = rwInAt(s, 0.1f + 0.07f * k, 1.1f)
            val fly = rwOutAt(s, 3.2f, 2.0f)
            val y = spot[1] + (2.4f - s) * 66f + (1f - appear) * 70f - 900f * fly
            if (!rwShowing(if (y > 880f || y < -spot[2] - 20f) 0f else appear * 0.82f)) return@RwArt
            translationX = m.x(spot[0] + sin(s * 0.7f + k * 2.1f) * 4f)
            translationY = m.y(y)
            val rise = sin(PI.toFloat() * fly) * 14f
            rwBlurAlong(0f, rise, both = maxOf(spot[3], rise))
        }
    }
    RwText("Again and again\n\nYou came back to\nthis folder", m.type(32f, density, alpha = RwSoft, lineHeight = 1.03f)) {
        val s = seconds()
        val e = rwInAt(s, 0.1f)
        val l = rwOutAt(s, d, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(rwLerp(80f, 36f, rwMoveAt(s, 0.5f, 3.9f)) + 70f * (1f - e) - 300f * l)
        translationY = m.y(193f)
        rwBlurAlong((1f - e) * 12f + l * 16f, 0f)
    }
    for (k in RwBubbleSpots.indices) {
        val spot = RwBubbleSpots[k]
        RwArt(bubbles.getOrNull(k % bubbles.size.coerceAtLeast(1)), m, density, spot[2], CircleShape, RwArtTile) {
            val s = seconds()
            val appear = rwInAt(s, 0.05f + 0.08f * k, 0.9f)
            val fly = rwOutAt(s, 3.1f, 2.0f)
            val y = spot[1] + (2.4f - s) * 110f + (1f - appear) * 120f - 1050f * fly
            if (!rwShowing(if (y > 880f || y < -spot[2] - 20f) 0f else appear)) return@RwArt
            val sc = rwLerp(0.7f, 1f, appear)
            scaleX = sc; scaleY = sc
            translationX = m.x(spot[0] + sin(s * 0.9f + k * 1.3f) * 5f)
            translationY = m.y(y)
            rwBlurAlong(0f, sin(PI.toFloat() * fly) * 18f + (1f - appear) * 8f)
        }
    }
    RwArt(hero.coverModel, m, density, RwHeroCircle, CircleShape, RwArtTile) {
        val s = seconds()
        val e = rwInAt(s, 4.9f, 1.3f)
        val l = if (handsOff) 0f else rwOutAt(s, d, 0.9f)
        if (!rwShowing(if (handsOff && s >= d) 0f else e * (1f - l))) return@RwArt
        val sc = rwLerp(0.86f, 1f, e)
        scaleX = sc; scaleY = sc
        translationX = m.x(RwHeroCircleX - 320f * l)
        translationY = m.y(RwHeroCircleY + (1f - e) * 560f)
        rwBlurAlong(l * 16f, (1f - e) * 18f)
    }
    RwText(hero.name, m.type(63f, density, align = TextAlign.End), width = m.dp(330f, density), minSize = m.sp(34f, density)) {
        val s = seconds()
        val e = rwInAt(s, 5.5f)
        val l = rwOutAt(s, d, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(362f) - size.width - m.s(320f) * l
        translationY = m.y(624f + (1f - e) * 40f)
        rwBlurAlong(l * 16f, (1f - e) * 14f)
    }
    val vidLabel = "${rwFormatNumber(hero.videoCount.toLong())} video${if (hero.videoCount == 1) "" else "s"}"
    RwText(vidLabel, m.type(23f, density)) {
        val s = seconds()
        val e = rwInAt(s, 5.65f)
        val l = rwOutAt(s, d + 0.04f, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(364f) - size.width - m.s(320f) * l
        translationY = m.y(667f + (1f - e) * 36f)
        rwBlurAlong(l * 16f, (1f - e) * 12f)
    }
    RwText("${rwFormatNumber(mins.toLong())} minute${if (mins == 1) "" else "s"}", m.type(23f, density)) {
        val s = seconds()
        val e = rwInAt(s, 5.8f)
        val l = rwOutAt(s, d + 0.08f, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(363f) - size.width - m.s(320f) * l
        translationY = m.y(703f + (1f - e) * 36f)
        rwBlurAlong(l * 16f, (1f - e) * 12f)
    }
}

// --- 5. FOLDER_LIST: winner circle hands off into rank 1 while 2..5 fly on zigzag arc ---
@Composable
private fun RwFolderListScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewrapChapter.FOLDER_LIST.durationSec
    val folders = stats.topFolders.take(5)
    fun listMove(i: Int, s: Float) = rwMoveAt(s, 0.09f * i, 1.5f)
    fun listLeft(i: Int, s: Float): Float {
        val p = listMove(i, s)
        val from = if (i == 0) RwHeroCircleX else RwListX + 420f
        return rwLerp(from, RwListX, p) + RwListZig[i] * sin(PI.toFloat() * p)
    }
    fun listTop(i: Int, s: Float): Float {
        val p = listMove(i, s)
        return if (i == 0) rwLerp(RwHeroCircleY, RwListTops[0], p) else RwListTops[i] + RwListStretch[i] * (1f - p)
    }
    fun listSize(i: Int, s: Float) = if (i == 0) rwLerp(RwHeroCircle, RwListCircle, listMove(0, s)) else RwListCircle

    RwText("my top folders", m.type(34f, density)) {
        val s = seconds()
        val e = rwInAt(s, 0.8f)
        val l = rwOutAt(s, d, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(37f)
        translationY = m.y(163f - (1f - e) * 24f - l * 40f)
        rwBlurAlong(0f, (1f - e) * 12f + l * 12f)
    }
    folders.forEachIndexed { i, folder ->
        fun leave(s: Float) = rwOutAt(s, d - 0.1f + 0.06f * i, 0.9f)
        val base = if (i == 0) RwHeroCircle else RwListCircle
        RwArt(folder.coverModel, m, density, base, CircleShape, RwArtTile) {
            val s = seconds()
            val appear = if (i == 0) (if (s >= 0f) 1f else 0f) else rwInAt(s, 0.09f * i, 0.6f)
            val l = leave(s)
            if (!rwShowing(appear * (1f - l))) return@RwArt
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = listSize(i, s) / base
            scaleX = sc; scaleY = sc
            translationX = m.x(listLeft(i, s) - 360f * l)
            translationY = m.y(listTop(i, s))
            rwBlurAlong(sin(PI.toFloat() * listMove(i, s)) * (if (i == 0) 6f else 14f) + l * 16f, 0f)
        }
        fun labelIn(s: Float) = if (i == 0) rwInAt(s, 0.9f, 0.6f) else rwInAt(s, 0.09f * i + 0.2f, 0.7f)
        RwText("${i + 1}", m.type(32f, density)) {
            val s = seconds()
            val l = leave(s)
            if (!rwShowing(labelIn(s) * (1f - l))) return@RwText
            val circle = listSize(i, s)
            translationX = m.x(listLeft(i, s) + circle + 31f - 360f * l)
            translationY = m.y(listTop(i, s) + circle * 0.52f)
            rwBlurAlong(sin(PI.toFloat() * listMove(i, s)) * 12f + l * 16f, 0f)
        }
        RwText(folder.name, m.type(20f, density), width = m.dp(220f, density)) {
            val s = seconds()
            val l = leave(s)
            if (!rwShowing(labelIn(s) * (1f - l))) return@RwText
            val circle = listSize(i, s)
            translationX = m.x(listLeft(i, s) + circle + 31f - 360f * l)
            translationY = m.y(listTop(i, s) + circle * 0.52f + 24f)
            rwBlurAlong(sin(PI.toFloat() * listMove(i, s)) * 12f + l * 16f, 0f)
        }
    }
}

// --- 6. VIDEOS DECK (Mochy RewarpSongsScene) ---
private val RwDeckOrder = intArrayOf(4, 3, -2, 2, -1, 1, 0)
private fun rwDeckIdx(j: Int): Int = when (j) { 0 -> 0; -1 -> 1; 1 -> 2; -2 -> 3; 2 -> 4; 3 -> 5; else -> 6 }
private fun rwDeckDrift(pace: Float, s: Float): Float {
    val settle = if (s > 3.7f) 0.35f * (1f - exp(-(s - 3.7f) / 0.35f)) else 0f
    return pace * (s.coerceIn(0f, 3.7f) + settle)
}

@Composable
private fun RwVideosDeckScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewrapChapter.VIDEOS.durationSec
    val covers = stats.allCoverModels
    val cardShape = rwCachedCornerShape(m.s(30f))
    val count = stats.videosWatchedCount

    for (k in 4 downTo 0) {
        val url = covers.getOrNull((5 + k) % covers.size.coerceAtLeast(1))
        RwArt(url, m, density, 190f, cardShape, RwArtTile) {
            val s = seconds()
            val e = rwInAt(s, 0.08f + 0.05f * k, 1.4f)
            val spread = rwMoveAt(s, 3.7f, 1.2f)
            val l = rwOutAt(s, d, 1.0f)
            if (!rwShowing(e * (1f - l))) return@RwArt
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = rwLerp(148f, 190f, spread) / 190f
            scaleX = sc; scaleY = sc
            val drifting = 74f + 110f * k + 24f * 4.05f - rwDeckDrift(24f, s)
            translationX = m.x(rwLerp(drifting, -65f + 140f * k, spread) + 330f * (1f - e))
            translationY = m.y(142f - 260f * l)
            rwBlurAlong((1f - e) * 16f + sin(PI.toFloat() * spread) * 6f + 2f, l * 16f)
        }
    }
    for (j in RwDeckOrder) {
        val url = covers.getOrNull(rwDeckIdx(j) % covers.size.coerceAtLeast(1))
        RwArt(url, m, density, 273f, cardShape, if (j == 0) RwArtFull else RwArtTile) {
            val s = seconds()
            val e = rwInAt(s, 0.04f * (j + 2), 1.4f)
            if (!rwShowing(if (s >= d) 0f else e)) return@RwArt
            val spread = rwMoveAt(s, 3.7f, 1.2f)
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = rwLerp(148f, 190f, spread) / 273f
            scaleX = sc; scaleY = sc
            val drifting = 87f + 110f * j + 30f * 4.05f - rwDeckDrift(30f, s)
            translationX = m.x(rwLerp(drifting, 119f + 211f * j, spread) + 330f * (1f - e))
            translationY = m.y(rwLerp(304f, 349f, spread))
            rwBlurAlong((1f - e) * 16f + sin(PI.toFloat() * spread) * 6f + 2f, 0f)
        }
    }
    val totalLines = listOf(
        Triple("In total you watched", 23f, 668f),
        Triple(rwFormatNumber(count.toLong()), 65f, 730f),
        Triple(if (stats.mode == RecapStoryMode.MONTHLY) "videos this month" else "videos this year", 23f, 761f),
    )
    totalLines.forEachIndexed { i, (text, px, baseline) ->
        RwText(text, m.type(px, density)) {
            val s = seconds()
            val e = rwInAt(s, 0.15f + 0.08f * i, 1.2f)
            val l = rwOutAt(s, 3.6f + 0.05f * i, 0.8f)
            if (!rwShowing(e * (1f - l))) return@RwText
            translationX = m.x((if (px > 30f) 46f else 44f) + 200f * (1f - e))
            translationY = m.y(baseline - 30f * l)
            rwBlurAlong((1f - e) * 16f, l * 12f)
        }
    }
    RwText("1", m.type(63f, density)) {
        val s = seconds()
        val e = rwInAt(s, 4.2f)
        val l = rwOutAt(s, d, 0.7f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(48f)
        translationY = m.y(648f + (1f - e) * 30f - l * 80f)
        rwBlurAlong(0f, (1f - e) * 12f + l * 12f)
    }
    RwText("became your fav", m.type(23f, density)) {
        val s = seconds()
        val e = rwInAt(s, 4.3f)
        val l = rwOutAt(s, d + 0.04f, 0.7f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(46f)
        translationY = m.y(686f + (1f - e) * 30f - l * 80f)
        rwBlurAlong(0f, (1f - e) * 12f + l * 12f)
    }
}

// --- 7. TOP_VIDEO (Mochy RewarpTopSongScene) ---
@Composable
private fun RwTopVideoScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val hero = stats.topVideo ?: return
    val density = LocalDensity.current
    val d = RewrapChapter.TOP_VIDEO.durationSec
    val covers = stats.allCoverModels
    val cardShape = rwCachedCornerShape(m.s(30f))

    for (j in RwDeckOrder) {
        val url = covers.getOrNull(rwDeckIdx(j) % covers.size.coerceAtLeast(1))
        RwArt(url, m, density, 273f, cardShape, if (j == 0) RwArtFull else RwArtTile) {
            val s = seconds()
            val l = rwOutAt(s, d, 1.2f)
            if (!rwShowing(if (s < 0f) 0f else 1f - rwSeg(l, 0.85f, 1f))) return@RwArt
            val p = rwMoveAt(s, 0f, 1.3f)
            transformOrigin = TransformOrigin(0f, 0f)
            val card = rwLerp(190f, 273f, p) * rwLerp(1f, 0.7f, l)
            val sc = card / 273f
            scaleX = sc; scaleY = sc
            translationX = m.x(rwLerp(119f + 211f * j, 69f + 277f * j, p) + (273f - card) * 0.5f * l)
            translationY = m.y(rwLerp(349f, 151f, p) + 700f * l)
            rwBlurAlong(sin(PI.toFloat() * p) * 6f, l * 20f)
        }
    }
    RwText("Top video", m.type(23f, density)) {
        val s = seconds()
        val e = rwInAt(s, 0.6f)
        val l = rwOutAt(s, d - 0.05f, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(34f)
        translationY = m.y(488f + (1f - e) * 40f + l * 180f)
        rwBlurAlong(0f, (1f - e) * 12f + l * 14f)
    }
    RwText(hero.displayName, m.type(63f, density), width = m.dp(340f, density), minSize = m.sp(30f, density)) {
        val s = seconds()
        val e = rwInAt(s, 0.72f)
        val l = rwOutAt(s, d - 0.02f, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(41f)
        translationY = m.y(557f + (1f - e) * 40f + l * 180f)
        rwBlurAlong(0f, (1f - e) * 14f + l * 14f)
    }
    val pct = (hero.playedPercentage.coerceIn(0f, 1f) * 100).toInt()
    val heroStat = hero.formattedDuration.takeIf { it.isNotBlank() } ?: "$pct%"
    RwText(heroStat, m.type(63f, density)) {
        val s = seconds()
        val e = rwInAt(s, 0.95f)
        val l = rwOutAt(s, d, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(358f) - size.width + m.s(60f) * (1f - e)
        translationY = m.y(681f + l * 180f)
        rwBlurAlong((1f - e) * 14f, l * 14f)
    }
    RwText(
        text = "in ${folderLabel(hero.parentPath)}",
        style = m.type(23f, density, align = TextAlign.End),
        width = m.dp(330f, density),
    ) {
        val s = seconds()
        val e = rwInAt(s, 1.05f)
        val l = rwOutAt(s, d + 0.03f, 0.8f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(357f) - size.width + m.s(60f) * (1f - e)
        translationY = m.y(719f + l * 180f)
        rwBlurAlong((1f - e) * 12f, l * 14f)
    }
}

// --- 8. RHYTHM REEL (Mochy RewarpGenreScene): vertical mood reel + 8 orbiting covers + 4-card stack ---
private val RwGenreStack = arrayOf(floatArrayOf(-22f, 135f), floatArrayOf(55f, 197f), floatArrayOf(181f, 292f), floatArrayOf(288f, 405f))

@Composable
private fun RwRhythmReelScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val d = RewrapChapter.RHYTHM.durationSec
    val covers = stats.allCoverModels
    val reelStyle = m.type(63f, density)
    val measurer = rememberTextMeasurer()
    val names = remember(stats.rhythmOptions, reelStyle) {
        stats.rhythmOptions.map { measurer.measure(it, reelStyle, softWrap = false, maxLines = 1) }
    }
    val spins = (names.size * 2 + 3).coerceAtLeast(9)
    val reelGap = 82f
    val reelLandAt = 4.6f

    Spacer(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val s = seconds()
                val l = rwOutAt(s, d, 0.9f)
                if (!rwShowing(rwInAt(s, 0f, 0.8f) * (1f - l))) return@graphicsLayer
                translationY = m.y(120f * l)
                val p = rwSeg(s, 0.1f, reelLandAt)
                val linesPerSec = spins * 3f * (1f - p) * (1f - p) / (reelLandAt - 0.1f)
                rwBlurAlong(0f, (linesPerSec * reelGap / 60f).coerceAtMost(20f) + l * 12f)
            }
            .drawBehind {
                val s = seconds()
                val u = -spins * (1f - rwEaseOutCubic(rwSeg(s, 0.1f, reelLandAt)))
                val landed = rwSmoothSeg(s, reelLandAt - 0.2f, reelLandAt + 0.6f)
                val first = floor(u - (900f - 669f) / reelGap).toInt() - 1
                val last = ceil(u + 669f / reelGap).toInt() + 1
                for (i in first..last) {
                    val alpha = if (i == 0) rwLerp(0.5f, 1f, landed) else 0.5f * (1f - landed)
                    if (alpha <= 0.003f) continue
                    val line = names[((i % names.size) + names.size) % names.size]
                    val baseline = m.y(669f + (u - i) * reelGap)
                    drawText(line, topLeft = Offset(m.x(47f), baseline - line.firstBaseline), alpha = alpha)
                }
            },
    )

    for (c in 0 until 8) {
        RwArt(covers.getOrNull(c % covers.size.coerceAtLeast(1)), m, density, 330f, rwCachedCornerShape(m.s(330f * 0.17f)), RwArtTile) {
            val s = seconds()
            val e = rwInAt(s, 0.1f + 0.04f * c, 1.1f)
            val zoom = rwOutAt(s, 3.6f, 1.4f)
            if (!rwShowing(e * (1f - rwSeg(zoom, 0.75f, 1f)))) return@RwArt
            val angle = 2f * PI.toFloat() * c / 8 + 0.5f * s - PI.toFloat() / 2f
            val radius = rwLerp(70f, 150f, e) * (1f + 3.6f * zoom)
            val cover = rwLerp(70f, 104f, e) * (1f + 2.2f * zoom)
            transformOrigin = TransformOrigin(0f, 0f)
            val sc = cover / 330f
            scaleX = sc; scaleY = sc
            translationX = m.x(200.5f) + m.s(radius * cos(angle) - cover / 2f)
            translationY = m.y(437f) + m.s(radius * sin(angle) - cover / 2f)
            rwBlurAlong(0f, 0f, (1f - e) * 10f + zoom * 18f)
        }
    }

    for (c in RwGenreStack.indices) {
        RwArt(covers.getOrNull(c % covers.size.coerceAtLeast(1)), m, density, 172f, rwCachedCornerShape(m.s(30f)), RwArtTile) {
            val s = seconds()
            val e = rwInAt(s, 4.9f + 0.08f * c, 1.2f)
            val drain = rwOutAt(s, d, 1.3f)
            if (!rwShowing(e * (1f - rwSeg(drain, 0.8f, 1f)))) return@RwArt
            translationX = m.x(RwGenreStack[c][0] - 360f * (1f - e) + 360f * drain)
            translationY = m.y(RwGenreStack[c][1] - 360f * (1f - e) + 480f * drain)
            rwBlurAlong(0f, 0f, (1f - e) * 16f + sin(PI.toFloat() * drain) * 16f)
        }
    }

    RwText("your watching mood", m.type(23f, density)) {
        val s = seconds()
        val e = rwInAt(s, 5.0f)
        val l = rwOutAt(s, d + 0.05f, 0.9f)
        if (!rwShowing(e * (1f - l))) return@RwText
        translationX = m.x(45f)
        translationY = m.y(705f + (1f - e) * 24f + 120f * l)
        rwBlurAlong(0f, (1f - e) * 10f + l * 12f)
    }
}

// --- 9. OUTRO: "See you next year" + "hold to share..." + giant drifting year ---
@Composable
private fun RwOutroScene(stats: KryptonRecapStats, m: RewrapMock, seconds: () -> Float) {
    val density = LocalDensity.current
    val brandWord = if (stats.mode == RecapStoryMode.MONTHLY) "Rewind" else "Rewrap"
    val outroTitle = if (stats.mode == RecapStoryMode.MONTHLY) "See you\nnext month" else "See you\nnext year"
    val bigText = if (stats.mode == RecapStoryMode.MONTHLY) stats.monthName.take(3).uppercase(Locale.getDefault()) else stats.year.toString()

    RwText(outroTitle, m.type(64f, density, alpha = 0.82f, lineHeight = 0.88f)) {
        val s = seconds()
        val e = rwInAt(s, 0.3f, 1.1f)
        if (!rwShowing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(187f + (1f - e) * 46f)
        rwBlurAlong(0f, (1f - e) * 16f)
    }
    RwText("hold to share for some\nsurprises!", m.type(26f, density, alpha = 0.6f, lineHeight = 0.9f)) {
        val s = seconds()
        val e = rwInAt(s, 0.65f)
        if (!rwShowing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(290f + (1f - e) * 30f)
        rwBlurAlong(0f, (1f - e) * 12f)
    }
    RwText(brandWord, m.type(62f, density, alpha = RwSoft)) {
        val s = seconds()
        val e = rwInAt(s, 0.9f)
        if (!rwShowing(e)) return@RwText
        translationX = m.x(28f)
        translationY = m.y(601f + (1f - e) * 40f)
        rwBlurAlong(0f, (1f - e) * 14f)
    }
    RwText(bigText, m.type(300f, density)) {
        val s = seconds()
        val e = rwInAt(s, 1.05f, 1.3f)
        if (!rwShowing(e)) return@RwText
        translationX = m.x(-6f - (s - 1.05f).coerceAtLeast(0f) * 7f)
        translationY = m.y(870f + (1f - e) * 160f)
        rwBlurAlong(0f, (1f - e) * 18f)
    }
}
