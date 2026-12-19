/*
 * Adapted from Mochy Music v10.4.0 (5812043e) — recap/StatsScreen.kt
 * Upstream repository: https://github.com/realidkroo/Mochy-Music
 * License: GNU General Public License v3.0 (GPL-3.0)
 *
 * Adapted 100% for Krypton Player Watching Stats using real Room library & playback state
 * flows (MediumDao + MediumStateDao). Zero synthetic or hardcoded statistics.
 */
package dev.roxy.kryptonplayer.settings.screens.stats

import android.net.Uri
import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.roxy.kryptonplayer.core.database.dao.MediumDao
import dev.roxy.kryptonplayer.core.database.dao.MediumStateDao
import dev.roxy.kryptonplayer.core.database.entities.MediumEntity
import dev.roxy.kryptonplayer.core.database.entities.MediumStateEntity
import dev.roxy.kryptonplayer.core.ui.R
import dev.roxy.kryptonplayer.core.ui.components.MochyMotion
import dev.roxy.kryptonplayer.core.ui.components.MochyScrollBlurHeader
import dev.roxy.kryptonplayer.core.ui.liquidglass.layerBackdrop
import dev.roxy.kryptonplayer.core.ui.liquidglass.rememberBackdrop
import dev.roxy.kryptonplayer.core.ui.preview.DayNightPreview
import dev.roxy.kryptonplayer.core.ui.theme.KryptonPlayerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.text.DateFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

private const val CLOUD_STREAMS_FOLDER_PATH = "__cloud_streams__"
private const val CLOUD_STREAMS_FOLDER_NAME = "Cloud & Network Streams"
private const val PagePaddingDp = 20
private val PagePadding = PagePaddingDp.dp
private val HeaderHeight = 62.dp
private val CardKeys = listOf("total", "folders", "formats", "topFolder", "topVideo", "weekday", "hour")

enum class StatsFilter {
    ALL_TIME,
    LAST_7_DAYS,
    LAST_30_DAYS,
    LAST_YEAR,
}

enum class StatsRangeMode(val label: String) {
    ALL_TIME("All Time"),
    WEEK("Week"),
    MONTH("Month"),
    YEAR("Year"),
}

data class FolderWatchStat(
    val folderPath: String,
    val folderName: String,
    val watchTimeMs: Long,
    val videoCount: Int,
)

data class FormatWatchStat(
    val label: String,
    val watchTimeMs: Long,
    val videoCount: Int,
    val fraction: Float,
)

data class ResolutionWatchStat(
    val label: String,
    val watchTimeMs: Long,
    val videoCount: Int,
)

data class VideoWatchStat(
    val video: MediumEntity,
    val state: MediumStateEntity,
    val watchTimeMs: Long,
    val percentWatched: Float,
)

data class StatsSummary(
    val totalWatchTimeMs: Long,
    val watchedVideosCount: Int,
    val totalVideosInLibrary: Int,
    val uniqueFoldersCount: Int,
    val totalLibrarySize: Long,
)

data class WatchingHabits(
    val activeDays: Int,
    val elapsedDays: Int,
    val longestStreak: Int,
    val currentStreak: Int,
    val biggestDayMs: Long,
    val biggestDayLabel: String?,
)

data class StatsUiState(
    val summary: StatsSummary = StatsSummary(0, 0, 0, 0, 0),
    val topVideos: List<VideoWatchStat> = emptyList(),
    val folderStats: List<FolderWatchStat> = emptyList(),
    val hourlyTrend: List<Pair<Int, Int>> = emptyList(),
    val dailyTrend: List<Pair<Int, Int>> = emptyList(),
    val favoriteFolder: FolderWatchStat? = null,
    val favoriteVideo: VideoWatchStat? = null,
    val rangeMode: StatsRangeMode = StatsRangeMode.ALL_TIME,
    val selectedPeriod: StatsPeriod = currentDefaultMonthPeriod(),
    val currentYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val currentMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    val firstPlayYear: Int = Calendar.getInstance().get(Calendar.YEAR),
    val firstPlayMonth: Int = Calendar.getInstance().get(Calendar.MONTH) + 1,
    val availableMonths: Set<StatsPeriod> = emptySet(),
    val availableYears: Set<StatsPeriod> = emptySet(),
    val tickActivity: Map<String, Float> = emptyMap(),
    val timelineMs: List<Long> = emptyList(),
    val timelineAxisLabels: List<String?> = emptyList(),
    val timelineBucketNames: List<String> = emptyList(),
    val timelineSubtitle: String = "",
    val previousTotalMs: Long? = null,
    val previousLabel: String? = null,
    val completedVideosCount: Int = 0,
    val completionRatePercent: Int? = null,
    val streamCount: Int = 0,
    val formatStats: List<FormatWatchStat> = emptyList(),
    val resolutionStats: List<ResolutionWatchStat> = emptyList(),
    val weekdayMs: List<Long> = List(7) { 0L },
    val weekdayCounts: List<Int> = List(7) { 0 },
    val hourMs: List<Long> = List(24) { 0L },
    val hourCounts: List<Int> = List(24) { 0 },
    val habits: WatchingHabits? = null,
)

private fun currentDefaultMonthPeriod(): StatsPeriod {
    val now = Calendar.getInstance()
    return StatsPeriod(
        kind = StatsPeriod.Kind.Month,
        year = now.get(Calendar.YEAR),
        month = now.get(Calendar.MONTH) + 1,
    )
}

@HiltViewModel
class StatsViewModel @Inject constructor(
    mediumDao: MediumDao,
    mediumStateDao: MediumStateDao,
) : ViewModel() {

    val selectedFilter = MutableStateFlow(StatsFilter.ALL_TIME)
    val selectedMode = MutableStateFlow(StatsRangeMode.ALL_TIME)
    val selectedPeriod = MutableStateFlow(currentDefaultMonthPeriod())

    private val allMediaFlow = mediumDao.getAll()
    private val allMediaStateFlow = mediumStateDao.getAll()

    val statsState = combine(
        allMediaFlow,
        allMediaStateFlow,
        selectedMode,
        selectedPeriod,
    ) { mediaList, stateList, mode, period ->
        computeStatsUiState(
            mediaList = mediaList,
            stateList = stateList,
            mode = mode,
            period = period,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsUiState(),
    )

    fun setFilter(filter: StatsFilter) {
        selectedFilter.value = filter
        val now = Calendar.getInstance()
        val cy = now.get(Calendar.YEAR)
        val cm = now.get(Calendar.MONTH) + 1
        when (filter) {
            StatsFilter.ALL_TIME -> selectedMode.value = StatsRangeMode.ALL_TIME
            StatsFilter.LAST_7_DAYS -> selectedMode.value = StatsRangeMode.WEEK
            StatsFilter.LAST_30_DAYS -> {
                selectedMode.value = StatsRangeMode.MONTH
                selectedPeriod.value = StatsPeriod(StatsPeriod.Kind.Month, cy, cm)
            }
            StatsFilter.LAST_YEAR -> {
                selectedMode.value = StatsRangeMode.YEAR
                selectedPeriod.value = StatsPeriod(StatsPeriod.Kind.Year, cy, 1)
            }
        }
    }

    fun selectRangeMode(mode: StatsRangeMode) {
        val now = Calendar.getInstance()
        val cy = now.get(Calendar.YEAR)
        val cm = now.get(Calendar.MONTH) + 1
        selectedMode.value = mode
        when (mode) {
            StatsRangeMode.ALL_TIME -> selectedFilter.value = StatsFilter.ALL_TIME
            StatsRangeMode.WEEK -> selectedFilter.value = StatsFilter.LAST_7_DAYS
            StatsRangeMode.MONTH -> {
                selectedFilter.value = StatsFilter.LAST_30_DAYS
                val current = selectedPeriod.value
                val available = statsState.value.availableMonths
                val target = when {
                    current.kind == StatsPeriod.Kind.Month && (available.isEmpty() || current in available) -> current
                    available.isNotEmpty() -> available.maxWithOrNull(compareBy({ it.year }, { it.month }))
                        ?: StatsPeriod(StatsPeriod.Kind.Month, cy, cm)
                    else -> StatsPeriod(StatsPeriod.Kind.Month, cy, cm)
                }
                selectedPeriod.value = target
            }
            StatsRangeMode.YEAR -> {
                selectedFilter.value = StatsFilter.LAST_YEAR
                val current = selectedPeriod.value
                val available = statsState.value.availableYears
                val target = when {
                    current.kind == StatsPeriod.Kind.Year && (available.isEmpty() || current in available) -> current
                    available.isNotEmpty() -> available.maxByOrNull { it.year }
                        ?: StatsPeriod(StatsPeriod.Kind.Year, cy, 1)
                    else -> StatsPeriod(StatsPeriod.Kind.Year, current.year.coerceAtMost(cy), 1)
                }
                selectedPeriod.value = target
            }
        }
    }

    fun selectPeriod(period: StatsPeriod) {
        selectedPeriod.value = period
        when (period.kind) {
            StatsPeriod.Kind.Month -> {
                selectedMode.value = StatsRangeMode.MONTH
                selectedFilter.value = StatsFilter.LAST_30_DAYS
            }
            StatsPeriod.Kind.Year -> {
                selectedMode.value = StatsRangeMode.YEAR
                selectedFilter.value = StatsFilter.LAST_YEAR
            }
        }
    }
}

private fun computeStatsUiState(
    mediaList: List<MediumEntity>,
    stateList: List<MediumStateEntity>,
    mode: StatsRangeMode,
    period: StatsPeriod,
): StatsUiState {
    val mediaMap = mediaList.associateBy { it.uriString }
    val nowCal = Calendar.getInstance()
    val nowMs = nowCal.timeInMillis
    val currentYear = nowCal.get(Calendar.YEAR)
    val currentMonth = nowCal.get(Calendar.MONTH) + 1
    val todayDayOfMonth = nowCal.get(Calendar.DAY_OF_MONTH)
    val todayDayOfYear = nowCal.get(Calendar.DAY_OF_YEAR)

    val cal = Calendar.getInstance()

    // Collect global calendar availability & ruler tick activity from all real watched rows
    val availableMonths = linkedSetOf<StatsPeriod>()
    val availableYears = linkedSetOf<StatsPeriod>()
    val dailyActivityMs = mutableMapOf<String, Long>()
    val monthlyActivityMs = mutableMapOf<String, Long>()
    var earliestMs: Long? = null

    stateList.forEach { state ->
        val playedAt = state.lastPlayedTime ?: return@forEach
        val watchMs = state.effectiveWatchDurationMs()
        if (watchMs <= 0L && playedAt <= 0L) return@forEach
        cal.timeInMillis = playedAt
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        availableMonths.add(StatsPeriod(StatsPeriod.Kind.Month, y, m))
        availableYears.add(StatsPeriod(StatsPeriod.Kind.Year, y, 1))
        val dayKey = "$y-$m-$d"
        val monthKey = "$y-$m"
        dailyActivityMs[dayKey] = (dailyActivityMs[dayKey] ?: 0L) + watchMs
        monthlyActivityMs[monthKey] = (monthlyActivityMs[monthKey] ?: 0L) + watchMs
        val currentEarliestMs = earliestMs
        if (currentEarliestMs == null || playedAt < currentEarliestMs) {
            earliestMs = playedAt
        }
    }

    val earliestCal = earliestMs?.let { ts ->
        Calendar.getInstance().apply { timeInMillis = ts }
    }

    val maxDayMs = (dailyActivityMs.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val maxMonthMs = (monthlyActivityMs.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val tickActivity = buildMap<String, Float> {
        dailyActivityMs.forEach { (k, v) -> put(k, (v.toFloat() / maxDayMs).coerceIn(0f, 1f)) }
        monthlyActivityMs.forEach { (k, v) -> put(k, (v.toFloat() / maxMonthMs).coerceIn(0f, 1f)) }
    }

    val firstPlayYear = earliestCal?.get(Calendar.YEAR) ?: currentYear
    val firstPlayMonth = (earliestCal?.get(Calendar.MONTH) ?: (currentMonth - 1)) + 1

    // Effective active period normalized for the active mode
    val effectivePeriod = when (mode) {
        StatsRangeMode.YEAR -> if (period.kind == StatsPeriod.Kind.Year) period else StatsPeriod(StatsPeriod.Kind.Year, period.year, 1)
        StatsRangeMode.MONTH -> if (period.kind == StatsPeriod.Kind.Month) period else StatsPeriod(StatsPeriod.Kind.Month, period.year, currentMonth)
        StatsRangeMode.ALL_TIME, StatsRangeMode.WEEK -> {
            if (period.kind == StatsPeriod.Kind.Month) period else StatsPeriod(StatsPeriod.Kind.Month, currentYear, currentMonth)
        }
    }

    // Filter bounds for current & previous periods (DST-safe Calendar boundaries)
    val (rangeStartMs, rangeEndMs) = periodBoundsMs(mode, effectivePeriod, nowMs)
    val (prevStartMs, prevEndMs, prevLabel) = previousPeriodBounds(mode, effectivePeriod, nowMs)

    val filteredStates = stateList.filter { state ->
        val effectiveWatchMs = state.effectiveWatchDurationMs()
        val playedAt = state.lastPlayedTime
        when (mode) {
            StatsRangeMode.ALL_TIME -> playedAt != null || effectiveWatchMs > 0L
            StatsRangeMode.WEEK, StatsRangeMode.MONTH, StatsRangeMode.YEAR -> {
                playedAt != null && playedAt in rangeStartMs..rangeEndMs
            }
        }
    }
    val filteredStateMap = filteredStates.associateBy { it.uriString }

    val previousTotalMs: Long? = if (prevStartMs != null && prevEndMs != null) {
        stateList.sumOf { state ->
            val playedAt = state.lastPlayedTime ?: return@sumOf 0L
            if (playedAt in prevStartMs..prevEndMs) state.effectiveWatchDurationMs() else 0L
        }.takeIf { it >= 60_000L }
    } else {
        null
    }

    // Summary calculations using real cumulative watch duration
    val totalWatchTime = filteredStates.sumOf { it.effectiveWatchDurationMs() }
    val watchedVideosCount = filteredStates.size
    val totalVideosInLibrary = mediaList.size
    val uniqueFoldersCount = mediaList.map { it.parentPath }.distinct().size
    val totalSize = mediaList.sumOf { it.size }

    val summary = StatsSummary(
        totalWatchTimeMs = totalWatchTime,
        watchedVideosCount = watchedVideosCount,
        totalVideosInLibrary = totalVideosInLibrary,
        uniqueFoldersCount = uniqueFoldersCount,
        totalLibrarySize = totalSize,
    )

    // Top Played Videos (local library + Cloud & Network Streams)
    var completedCount = 0
    var withDurationCount = 0
    val topVideos = filteredStates.mapNotNull { state ->
        val watchTime = state.effectiveWatchDurationMs()
        if (watchTime <= 0L) return@mapNotNull null
        val video = mediaMap[state.uriString] ?: createStreamFallbackMedium(state)
        val duration = video.duration
        val progressMs = maxOf(watchTime, state.playbackPosition.coerceAtLeast(0L))
        val percent = if (duration > 0L) {
            withDurationCount += 1
            val ratio = (progressMs.toFloat() / duration).coerceIn(0f, 1f)
            if (ratio >= 0.90f) completedCount += 1
            (watchTime.toFloat() / duration).coerceIn(0f, 1f)
        } else {
            0f
        }
        VideoWatchStat(video, state, watchTime, percent)
    }.sortedByDescending { it.watchTimeMs }

    val completionRatePercent = if (withDurationCount > 0) {
        ((completedCount * 100f) / withDurationCount).roundToInt().coerceIn(0, 100)
    } else {
        null
    }

    // Folder Distribution
    val indexedFolderStats = mediaList.groupBy { it.parentPath }.mapNotNull { (path, videos) ->
        val watchTime = videos.sumOf { video ->
            filteredStateMap[video.uriString]?.effectiveWatchDurationMs() ?: 0L
        }
        if (watchTime <= 0L) return@mapNotNull null
        val watchedInFolder = videos.count { video ->
            val state = filteredStateMap[video.uriString]
            state != null && state.effectiveWatchDurationMs() > 0L
        }
        FolderWatchStat(
            folderPath = path,
            folderName = folderDisplayName(path),
            watchTimeMs = watchTime,
            videoCount = watchedInFolder.coerceAtLeast(1),
        )
    }
    val unindexedWatchedStates = filteredStates.filter { state ->
        state.uriString !in mediaMap && state.effectiveWatchDurationMs() > 0L
    }
    val unindexedWatchTime = unindexedWatchedStates.sumOf { it.effectiveWatchDurationMs() }
    val folderStats = buildList {
        addAll(indexedFolderStats)
        if (unindexedWatchTime > 0L) {
            add(
                FolderWatchStat(
                    folderPath = CLOUD_STREAMS_FOLDER_PATH,
                    folderName = CLOUD_STREAMS_FOLDER_NAME,
                    watchTimeMs = unindexedWatchTime,
                    videoCount = unindexedWatchedStates.size,
                ),
            )
        }
    }.sortedByDescending { it.watchTimeMs }

    // Container format & resolution breakdown (100% real MediumEntity fields)
    val formatBuckets = mutableMapOf<String, Pair<Long, Int>>()
    val resolutionBuckets = mutableMapOf<String, Pair<Long, Int>>()
    topVideos.forEach { item ->
        val fmtLabel = resolveFormatLabel(item.video, isStream = item.video.parentPath == CLOUD_STREAMS_FOLDER_PATH)
        val prevFmt = formatBuckets[fmtLabel] ?: (0L to 0)
        formatBuckets[fmtLabel] = (prevFmt.first + item.watchTimeMs) to (prevFmt.second + 1)

        val resLabel = resolveResolutionTier(item.video.width, item.video.height)
        if (resLabel != null) {
            val prevRes = resolutionBuckets[resLabel] ?: (0L to 0)
            resolutionBuckets[resLabel] = (prevRes.first + item.watchTimeMs) to (prevRes.second + 1)
        }
    }
    val totalFormatMs = formatBuckets.values.sumOf { it.first }.coerceAtLeast(1L)
    val formatStats = formatBuckets.entries
        .sortedByDescending { it.value.first }
        .map { (label, pair) ->
            FormatWatchStat(
                label = label,
                watchTimeMs = pair.first,
                videoCount = pair.second,
                fraction = (pair.first.toFloat() / totalFormatMs).coerceIn(0f, 1f),
            )
        }
    val resolutionStats = resolutionBuckets.entries
        .sortedByDescending { it.value.first }
        .map { (label, pair) ->
            ResolutionWatchStat(
                label = label,
                watchTimeMs = pair.first,
                videoCount = pair.second,
            )
        }

    // Hourly & Weekday patterns (Monday-first for Mochi WeekdayBars, Sunday-first for legacy field)
    val hourlyCountsArr = IntArray(24)
    val hourlyMsArr = LongArray(24)
    val weekdayCountsLegacy = IntArray(7)
    val weekdayCountsMonFirst = IntArray(7)
    val weekdayMsMonFirst = LongArray(7)

    // Per-day watch aggregation inside filteredStates for habits/streaks
    val filteredDayWatchMs = mutableMapOf<Int, Long>() // packed yyyyMMdd key for DST-safe streak calculation
    val filteredDayLabel = mutableMapOf<Int, String>()

    filteredStates.forEach { state ->
        val playedAt = state.lastPlayedTime ?: return@forEach
        val watchMs = state.effectiveWatchDurationMs()
        cal.timeInMillis = playedAt

        val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
        hourlyCountsArr[hour] += 1
        hourlyMsArr[hour] += watchMs

        val dow = cal.get(Calendar.DAY_OF_WEEK)
        val sunFirstIdx = (dow - 1).coerceIn(0, 6)
        val monFirstIdx = ((dow + 5) % 7).coerceIn(0, 6)
        weekdayCountsLegacy[sunFirstIdx] += 1
        weekdayCountsMonFirst[monFirstIdx] += 1
        weekdayMsMonFirst[monFirstIdx] += watchMs

        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val packed = y * 10_000 + m * 100 + d
        filteredDayWatchMs[packed] = (filteredDayWatchMs[packed] ?: 0L) + watchMs
        if (packed !in filteredDayLabel) {
            filteredDayLabel[packed] = formatShortCalendarDate(cal)
        }
    }

    // Timeline chart series matching the selected period
    val timeline = buildTimelineSeries(
        mode = mode,
        period = effectivePeriod,
        filteredStates = filteredStates,
        currentYear = currentYear,
        currentMonth = currentMonth,
        firstPlayYear = firstPlayYear,
        firstPlayMonth = firstPlayMonth,
    )

    // Habits & streaks from real distinct lastPlayedTime days
    val habits = computeWatchingHabits(
        mode = mode,
        period = effectivePeriod,
        currentYear = currentYear,
        currentMonth = currentMonth,
        todayDayOfMonth = todayDayOfMonth,
        todayDayOfYear = todayDayOfYear,
        earliestCal = earliestCal,
        dayWatchMs = filteredDayWatchMs,
        dayLabels = filteredDayLabel,
    )

    return StatsUiState(
        summary = summary,
        topVideos = topVideos,
        folderStats = folderStats,
        hourlyTrend = hourlyCountsArr.mapIndexed { h, c -> h to c },
        dailyTrend = weekdayCountsLegacy.mapIndexed { d, c -> d to c },
        favoriteFolder = folderStats.firstOrNull(),
        favoriteVideo = topVideos.firstOrNull(),
        rangeMode = mode,
        selectedPeriod = effectivePeriod,
        currentYear = currentYear,
        currentMonth = currentMonth,
        firstPlayYear = firstPlayYear,
        firstPlayMonth = firstPlayMonth,
        availableMonths = availableMonths,
        availableYears = availableYears,
        tickActivity = tickActivity,
        timelineMs = timeline.values,
        timelineAxisLabels = timeline.axisLabels,
        timelineBucketNames = timeline.bucketNames,
        timelineSubtitle = timeline.subtitle,
        previousTotalMs = previousTotalMs,
        previousLabel = prevLabel,
        completedVideosCount = completedCount,
        completionRatePercent = completionRatePercent,
        streamCount = unindexedWatchedStates.size,
        formatStats = formatStats,
        resolutionStats = resolutionStats,
        weekdayMs = weekdayMsMonFirst.toList(),
        weekdayCounts = weekdayCountsMonFirst.toList(),
        hourMs = hourlyMsArr.toList(),
        hourCounts = hourlyCountsArr.toList(),
        habits = habits,
    )
}

private data class TimelineSeries(
    val values: List<Long>,
    val axisLabels: List<String?>,
    val bucketNames: List<String>,
    val subtitle: String,
)

private fun buildTimelineSeries(
    mode: StatsRangeMode,
    period: StatsPeriod,
    filteredStates: List<MediumStateEntity>,
    currentYear: Int,
    currentMonth: Int,
    firstPlayYear: Int,
    firstPlayMonth: Int,
): TimelineSeries {
    val cal = Calendar.getInstance()
    return when (mode) {
        StatsRangeMode.WEEK -> {
            val startDay = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_YEAR, -6)
            }
            val keys = ArrayList<Int>(7)
            val shortNames = ArrayList<String>(7)
            val fullNames = ArrayList<String>(7)
            val cursor = startDay.clone() as Calendar
            for (i in 0 until 7) {
                val y = cursor.get(Calendar.YEAR)
                val m = cursor.get(Calendar.MONTH) + 1
                val d = cursor.get(Calendar.DAY_OF_MONTH)
                keys.add(y * 10_000 + m * 100 + d)
                shortNames.add(statsDayShortName(cursor.get(Calendar.DAY_OF_WEEK)))
                fullNames.add(formatShortCalendarDate(cursor))
                cursor.add(Calendar.DAY_OF_YEAR, 1)
            }
            val totals = LongArray(7)
            val keyToIdx = keys.withIndex().associate { it.value to it.index }
            filteredStates.forEach { state ->
                val playedAt = state.lastPlayedTime ?: return@forEach
                cal.timeInMillis = playedAt
                val packed = cal.get(Calendar.YEAR) * 10_000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH)
                val idx = keyToIdx[packed] ?: return@forEach
                totals[idx] += state.effectiveWatchDurationMs()
            }
            TimelineSeries(
                values = totals.toList(),
                axisLabels = shortNames,
                bucketNames = fullNames,
                subtitle = "Last 7 days by latest play date",
            )
        }
        StatsRangeMode.MONTH -> {
            val days = period.lengthOfMonth()
            val totals = LongArray(days)
            val shortMonth = statsMonthShortName(period.month)
            filteredStates.forEach { state ->
                val playedAt = state.lastPlayedTime ?: return@forEach
                cal.timeInMillis = playedAt
                if (cal.get(Calendar.YEAR) == period.year && cal.get(Calendar.MONTH) + 1 == period.month) {
                    val idx = (cal.get(Calendar.DAY_OF_MONTH) - 1).coerceIn(0, days - 1)
                    totals[idx] += state.effectiveWatchDurationMs()
                }
            }
            TimelineSeries(
                values = totals.toList(),
                axisLabels = (0 until days).map { i -> if (i == 0 || (i + 1) % 7 == 0) "${i + 1}" else null },
                bucketNames = (0 until days).map { i -> "$shortMonth ${i + 1}" },
                subtitle = "Every day in ${statsMonthFullName(period.month)}",
            )
        }
        StatsRangeMode.YEAR -> {
            val totals = LongArray(12)
            filteredStates.forEach { state ->
                val playedAt = state.lastPlayedTime ?: return@forEach
                cal.timeInMillis = playedAt
                if (cal.get(Calendar.YEAR) == period.year) {
                    val idx = cal.get(Calendar.MONTH).coerceIn(0, 11)
                    totals[idx] += state.effectiveWatchDurationMs()
                }
            }
            TimelineSeries(
                values = totals.toList(),
                axisLabels = (0 until 12).map { i -> if (i % 3 == 0) statsMonthShortName(i + 1) else null },
                bucketNames = (0 until 12).map { i -> statsMonthFullName(i + 1) },
                subtitle = "Every month in ${period.year}",
            )
        }
        StatsRangeMode.ALL_TIME -> {
            val months = mutableListOf<Pair<Int, Int>>()
            var y = firstPlayYear
            var m = firstPlayMonth
            var guard = 0
            while ((y < currentYear || (y == currentYear && m <= currentMonth)) && guard < 120) {
                months.add(y to m)
                m += 1
                if (m > 12) {
                    m = 1
                    y += 1
                }
                guard += 1
            }
            if (months.size > 12) {
                val trimmed = months.takeLast(12)
                months.clear()
                months.addAll(trimmed)
            }
            if (months.isEmpty()) {
                months.add(currentYear to currentMonth)
            }
            val keyToIdx = months.withIndex().associate { it.value to it.index }
            val totals = LongArray(months.size)
            filteredStates.forEach { state ->
                val playedAt = state.lastPlayedTime ?: return@forEach
                cal.timeInMillis = playedAt
                val idx = keyToIdx[cal.get(Calendar.YEAR) to (cal.get(Calendar.MONTH) + 1)] ?: return@forEach
                totals[idx] += state.effectiveWatchDurationMs()
            }
            val labelStep = when {
                months.size <= 6 -> 1
                months.size <= 10 -> 2
                else -> 3
            }
            TimelineSeries(
                values = totals.toList(),
                axisLabels = months.indices.map { i ->
                    if (i % labelStep == 0 || i == months.lastIndex) {
                        val pair = months[i]
                        statsMonthShortName(pair.second)
                    } else {
                        null
                    }
                },
                bucketNames = months.map { (yr, mo) -> "${statsMonthShortName(mo)} $yr" },
                subtitle = if (months.size == 1) {
                    "Watch time in ${statsMonthFullName(months.first().second)} ${months.first().first}"
                } else {
                    "Monthly trend across your recent activity"
                },
            )
        }
    }
}

private fun computeWatchingHabits(
    mode: StatsRangeMode,
    period: StatsPeriod,
    currentYear: Int,
    currentMonth: Int,
    todayDayOfMonth: Int,
    todayDayOfYear: Int,
    earliestCal: Calendar?,
    dayWatchMs: Map<Int, Long>,
    dayLabels: Map<Int, String>,
): WatchingHabits? {
    if (dayWatchMs.isEmpty()) return null

    // Sort unique calendar days and compute DST-safe consecutive streaks via Calendar.add
    val sortedPacked = dayWatchMs.keys.sorted()
    val daySet = dayWatchMs.keys.toSet()

    fun packedToCal(packed: Int): Calendar {
        val y = packed / 10_000
        val m = (packed / 100) % 100
        val d = packed % 100
        return Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, (m - 1).coerceIn(0, 11))
            set(Calendar.DAY_OF_MONTH, d)
        }
    }

    fun calToPacked(c: Calendar): Int =
        c.get(Calendar.YEAR) * 10_000 + (c.get(Calendar.MONTH) + 1) * 100 + c.get(Calendar.DAY_OF_MONTH)

    var longestStreak = 1
    var run = 1
    for (i in 1 until sortedPacked.size) {
        val prevCal = packedToCal(sortedPacked[i - 1])
        prevCal.add(Calendar.DAY_OF_YEAR, 1)
        if (calToPacked(prevCal) == sortedPacked[i]) {
            run += 1
            if (run > longestStreak) longestStreak = run
        } else {
            run = 1
        }
    }

    // Current streak ending today or yesterday
    var currentStreak = 0
    val cursor = Calendar.getInstance()
    if (calToPacked(cursor) !in daySet) {
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }
    while (calToPacked(cursor) in daySet) {
        currentStreak += 1
        cursor.add(Calendar.DAY_OF_YEAR, -1)
    }

    val activeDays = dayWatchMs.size
    val elapsedDays = when (mode) {
        StatsRangeMode.WEEK -> 7
        StatsRangeMode.MONTH -> if (period.year == currentYear && period.month == currentMonth) {
            todayDayOfMonth.coerceAtLeast(activeDays)
        } else {
            period.lengthOfMonth().coerceAtLeast(activeDays)
        }
        StatsRangeMode.YEAR -> if (period.year == currentYear) {
            todayDayOfYear.coerceAtLeast(activeDays)
        } else {
            val yc = Calendar.getInstance().apply {
                clear()
                set(Calendar.YEAR, period.year)
                set(Calendar.MONTH, Calendar.DECEMBER)
                set(Calendar.DAY_OF_MONTH, 31)
            }
            yc.get(Calendar.DAY_OF_YEAR).coerceAtLeast(activeDays)
        }
        StatsRangeMode.ALL_TIME -> {
            val firstMs = earliestCal?.timeInMillis ?: System.currentTimeMillis()
            val spanDays = (TimeUnit.MILLISECONDS.toDays((System.currentTimeMillis() - firstMs).coerceAtLeast(0L)) + 1L).toInt()
            spanDays.coerceAtLeast(activeDays)
        }
    }

    val bestEntry = dayWatchMs.maxByOrNull { it.value }
    return WatchingHabits(
        activeDays = activeDays,
        elapsedDays = elapsedDays.coerceAtLeast(1),
        longestStreak = longestStreak,
        currentStreak = currentStreak,
        biggestDayMs = bestEntry?.value ?: 0L,
        biggestDayLabel = bestEntry?.let { dayLabels[it.key] },
    )
}

private fun periodBoundsMs(mode: StatsRangeMode, period: StatsPeriod, nowMs: Long): Pair<Long, Long> {
    return when (mode) {
        StatsRangeMode.ALL_TIME -> 0L to Long.MAX_VALUE
        StatsRangeMode.WEEK -> (nowMs - TimeUnit.DAYS.toMillis(7)) to nowMs
        StatsRangeMode.MONTH -> {
            val start = Calendar.getInstance().apply {
                clear()
                set(Calendar.YEAR, period.year)
                set(Calendar.MONTH, (period.month - 1).coerceIn(0, 11))
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val end = (start.clone() as Calendar).apply {
                add(Calendar.MONTH, 1)
                add(Calendar.MILLISECOND, -1)
            }
            start.timeInMillis to end.timeInMillis
        }
        StatsRangeMode.YEAR -> {
            val start = Calendar.getInstance().apply {
                clear()
                set(Calendar.YEAR, period.year)
                set(Calendar.MONTH, Calendar.JANUARY)
                set(Calendar.DAY_OF_MONTH, 1)
            }
            val end = (start.clone() as Calendar).apply {
                add(Calendar.YEAR, 1)
                add(Calendar.MILLISECOND, -1)
            }
            start.timeInMillis to end.timeInMillis
        }
    }
}

private data class PreviousBounds(
    val startMs: Long?,
    val endMs: Long?,
    val label: String?,
)

private fun previousPeriodBounds(mode: StatsRangeMode, period: StatsPeriod, nowMs: Long): PreviousBounds {
    return when (mode) {
        StatsRangeMode.ALL_TIME -> PreviousBounds(null, null, null)
        StatsRangeMode.WEEK -> PreviousBounds(
            startMs = nowMs - TimeUnit.DAYS.toMillis(14),
            endMs = nowMs - TimeUnit.DAYS.toMillis(7) - 1L,
            label = "prior 7d",
        )
        StatsRangeMode.MONTH -> {
            val prev = period.previous()
            val (s, e) = periodBoundsMs(StatsRangeMode.MONTH, prev, nowMs)
            PreviousBounds(s, e, statsMonthFullName(prev.month))
        }
        StatsRangeMode.YEAR -> {
            val prev = period.previous()
            val (s, e) = periodBoundsMs(StatsRangeMode.YEAR, prev, nowMs)
            PreviousBounds(s, e, "${prev.year}")
        }
    }
}

private fun resolveFormatLabel(video: MediumEntity, isStream: Boolean): String {
    if (isStream) return "Stream"
    val rawFmt = video.format?.trim()?.takeIf { it.isNotEmpty() }
    val ext = video.name.substringAfterLast('.', "").trim().takeIf { it.length in 2..5 }
    val token = (rawFmt ?: ext ?: "Other").uppercase(Locale.US)
    return when {
        "MATROSKA" in token || "MKV" in token -> "MKV"
        "MP4" in token || "MPEG-4" in token || "M4V" in token -> "MP4"
        "WEBM" in token -> "WEBM"
        "AVI" in token -> "AVI"
        "QUICKTIME" in token || "MOV" in token -> "MOV"
        "MPEG" in token || "TS" == token -> "MPEG-TS"
        "FLV" in token -> "FLV"
        else -> token.take(10)
    }
}

private fun resolveResolutionTier(width: Int, height: Int): String? {
    val shortSide = minOf(width, height)
    val longSide = maxOf(width, height)
    if (longSide <= 0 || shortSide <= 0) return null
    return when {
        longSide >= 3800 || shortSide >= 2100 -> "4K UHD"
        longSide >= 2500 || shortSide >= 1400 -> "1440p"
        longSide >= 1900 || shortSide >= 1000 -> "1080p"
        longSide >= 1200 || shortSide >= 700 -> "720p"
        else -> "SD"
    }
}

private fun statsDayShortName(calendarDayOfWeek: Int): String {
    val names = DateFormatSymbols.getInstance().shortWeekdays
    return names.getOrNull(calendarDayOfWeek).orEmpty().take(3)
}

private fun formatShortCalendarDate(cal: Calendar): String {
    val dow = statsDayShortName(cal.get(Calendar.DAY_OF_WEEK))
    val mon = statsMonthShortName(cal.get(Calendar.MONTH) + 1)
    return "$dow, $mon ${cal.get(Calendar.DAY_OF_MONTH)}"
}

private fun weekdayFullName(monFirstIdx: Int): String {
    val calDay = when (monFirstIdx) {
        0 -> Calendar.MONDAY
        1 -> Calendar.TUESDAY
        2 -> Calendar.WEDNESDAY
        3 -> Calendar.THURSDAY
        4 -> Calendar.FRIDAY
        5 -> Calendar.SATURDAY
        else -> Calendar.SUNDAY
    }
    return DateFormatSymbols.getInstance().weekdays.getOrNull(calDay).orEmpty().ifBlank { "Day" }
}

private fun weekdayNarrowLabels(): List<String> {
    val shorts = DateFormatSymbols.getInstance().shortWeekdays
    val order = listOf(
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY,
        Calendar.SUNDAY,
    )
    return order.map { shorts.getOrNull(it).orEmpty().take(1).ifBlank { "-" } }
}

private fun formatHourLabel(hour: Int): String = when (hour) {
    0 -> "12 AM"
    12 -> "12 PM"
    in 1..11 -> "$hour AM"
    else -> "${hour - 12} PM"
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    onNavigateUp: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.statsState.collectAsState()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val backdrop = rememberBackdrop(StatsCanvasColor)
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    // Start Total and Weekday expanded so live charts shine immediately on open
    val expanded = remember {
        mutableStateMapOf<String, Boolean>(
            "total" to true,
            "weekday" to true,
        )
    }
    val allOpen = CardKeys.all { expanded[it] == true }

    var showPickerSheet by remember { mutableStateOf(false) }

    val collapse by remember {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / with(density) { 90.dp.toPx() }).coerceIn(0f, 1f)
            }
        }
    }
    val titleGone by remember { derivedStateOf { collapse > 0.5f } }
    val morph by animateFloatAsState(
        targetValue = if (titleGone) 1f else 0f,
        animationSpec = tween(durationMillis = 520, easing = StatsEmphasized),
        label = "stats_top_bar_morph",
    )

    val rangeLinkText = when (uiState.rangeMode) {
        StatsRangeMode.ALL_TIME -> "All Time"
        StatsRangeMode.WEEK -> "Last 7 Days"
        StatsRangeMode.MONTH -> "${uiState.selectedPeriod.year}"
        StatsRangeMode.YEAR -> "Yearly"
    }

    val rulerAvailable = remember(uiState.rangeMode, uiState.availableMonths, uiState.availableYears) {
        if (uiState.rangeMode == StatsRangeMode.YEAR) uiState.availableYears else uiState.availableMonths
    }
    val rulerPeriod = remember(uiState.rangeMode, uiState.selectedPeriod, uiState.availableMonths, uiState.currentYear, uiState.currentMonth) {
        when (uiState.rangeMode) {
            StatsRangeMode.YEAR -> uiState.selectedPeriod
            StatsRangeMode.MONTH -> uiState.selectedPeriod
            StatsRangeMode.ALL_TIME, StatsRangeMode.WEEK -> {
                uiState.availableMonths.maxWithOrNull(compareBy({ it.year }, { it.month }))
                    ?: StatsPeriod(StatsPeriod.Kind.Month, uiState.currentYear, uiState.currentMonth)
            }
        }
    }
    val showRuler = uiState.rangeMode == StatsRangeMode.MONTH ||
        uiState.rangeMode == StatsRangeMode.YEAR ||
        (uiState.rangeMode == StatsRangeMode.ALL_TIME && uiState.availableMonths.isNotEmpty())

    val hasWatchActivity = uiState.summary.watchedVideosCount > 0 ||
        uiState.topVideos.isNotEmpty() ||
        uiState.folderStats.isNotEmpty()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StatsCanvasColor),
    ) {
        // Content layer captured into backdrop; MochyScrollBlurHeader is a strict sibling below
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .background(StatsCanvasColor),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = topInset + 76.dp, bottom = 72.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = "title") {
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PagePadding)
                            .graphicsLayer { alpha = (1f - collapse * 1.15f).coerceIn(0f, 1f) },
                    ) {
                        Text(
                            text = "Stats",
                            style = statsTextStyle(42f, tracking = -1.6f),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = rangeLinkText,
                            style = statsTextStyle(21f, color = StatsInkMuted, tracking = -0.5f),
                            modifier = Modifier
                                .padding(bottom = 6.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showPickerSheet = true }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }

                item(key = "range_switcher") {
                    RangeModePillSwitcher(
                        selected = uiState.rangeMode,
                        onSelect = viewModel::selectRangeMode,
                        modifier = Modifier.padding(horizontal = PagePadding, vertical = 14.dp),
                    )
                }

                item(key = "ruler") {
                    AnimatedVisibility(
                        visible = showRuler,
                        enter = expandVertically(tween(340, easing = StatsEmphasized)) + fadeIn(tween(240)),
                        exit = shrinkVertically(tween(260, easing = StatsEmphasized)) + fadeOut(tween(160)),
                    ) {
                        Column {
                            if (uiState.rangeMode == StatsRangeMode.ALL_TIME) {
                                Text(
                                    text = "Scrub or tap a month to zoom in",
                                    style = statsTextStyle(11f, FontWeight.Medium, StatsInkMuted, 0f),
                                    modifier = Modifier.padding(start = PagePadding, bottom = 2.dp),
                                )
                            }
                            WatchingStatsRuler(
                                selected = rulerPeriod,
                                available = rulerAvailable,
                                currentYear = uiState.currentYear,
                                tickActivity = uiState.tickActivity,
                                labelStart = PagePadding,
                                onSelect = viewModel::selectPeriod,
                            )
                        }
                    }
                }

                item(key = "expand_all") {
                    if (hasWatchActivity) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .padding(start = PagePadding, top = 6.dp, bottom = 12.dp)
                                .clip(CircleShape)
                                .background(StatsChipBgColor)
                                .clickable {
                                    val open = !allOpen
                                    CardKeys.forEach { expanded[it] = open }
                                }
                                .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
                        ) {
                            Text(
                                text = if (allOpen) "Collapse all" else "Expand all",
                                style = statsTextStyle(13f, FontWeight.SemiBold, tracking = 0f),
                            )
                            Spacer(Modifier.width(4.dp))
                            StatsExpandChevron(open = allOpen, sizeDp = 18)
                        }
                    }
                }

                item(key = "stats_body") {
                    val transitionKey = "${uiState.rangeMode}-${uiState.selectedPeriod.kind}-${uiState.selectedPeriod.year}-${uiState.selectedPeriod.month}"
                    AnimatedContent(
                        targetState = transitionKey,
                        transitionSpec = {
                            (fadeIn(tween(280, easing = StatsEmphasized)) +
                                slideInVertically(tween(320, easing = StatsEmphasized)) { it / 18 }) togetherWith
                                (fadeOut(tween(180)) + slideOutVertically(tween(200)) { -it / 24 })
                        },
                        label = "stats_range_content",
                    ) { _ ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (!hasWatchActivity) {
                                EmptyWatchingStatsCard(
                                    mode = uiState.rangeMode,
                                    period = uiState.selectedPeriod,
                                    onViewAllTime = { viewModel.selectRangeMode(StatsRangeMode.ALL_TIME) },
                                )
                            } else {
                                TotalWatchCard(uiState = uiState, expanded = expanded)

                                if (uiState.folderStats.isNotEmpty()) {
                                    FolderBreakdownCard(uiState = uiState, expanded = expanded)
                                }

                                if (uiState.formatStats.isNotEmpty()) {
                                    FormatBreakdownCard(uiState = uiState, expanded = expanded)
                                }

                                uiState.favoriteFolder?.let { topFolder ->
                                    TopFolderCard(uiState = uiState, top = topFolder, expanded = expanded)
                                }

                                uiState.favoriteVideo?.let { topVideo ->
                                    TopVideoCard(uiState = uiState, top = topVideo, expanded = expanded)
                                }

                                if (uiState.weekdayMs.any { it > 0L } || uiState.hourMs.any { it > 0L } || uiState.habits != null) {
                                    Text(
                                        text = "When you watch most",
                                        style = statsTextStyle(16f),
                                        modifier = Modifier.padding(
                                            start = PagePadding,
                                            end = PagePadding,
                                            top = 18.dp,
                                            bottom = 10.dp,
                                        ),
                                    )
                                }

                                if (uiState.weekdayMs.any { it > 0L }) {
                                    WeekdayCard(uiState = uiState, expanded = expanded)
                                }

                                if (uiState.hourMs.any { it > 0L }) {
                                    HourCard(uiState = uiState, expanded = expanded)
                                }

                                uiState.habits?.let { habits ->
                                    HabitsCard(uiState = uiState, habits = habits)
                                }

                                Text(
                                    text = "All watching stats stay strictly on your device. Daily and hourly patterns use each video's latest play timestamp.",
                                    style = statsTextStyle(11f, FontWeight.Medium, StatsInkMuted, 0f),
                                    modifier = Modifier.padding(horizontal = PagePadding + 4.dp, vertical = 14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Scroll-reactive frosted obsidian glass top bar (sibling outside layerBackdrop)
        MochyScrollBlurHeader(
            scrollFraction = collapse,
            backdrop = backdrop,
            tintColor = StatsCanvasColor,
            maxBlurRadius = 26.dp,
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .align(Alignment.Center)
                    .height(HeaderHeight)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xE0181A22),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.12f)),
                ) {
                    IconButton(
                        onClick = onNavigateUp,
                        modifier = Modifier.size(38.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.mochy_arrow_back_ios),
                            contentDescription = "Back",
                            tint = StatsInk,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    // Morphing compact title that materializes smoothly as the hero title scrolls away
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = morph
                                val scaleVal = 0.92f + morph * 0.08f
                                scaleX = scaleVal
                                scaleY = scaleVal
                                transformOrigin = TransformOrigin(0f, 0.5f)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                    renderEffect = statsSoftElementBlur((1f - morph) * 12f)
                                }
                            }
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = morph > 0.5f) { showPickerSheet = true }
                            .padding(vertical = 2.dp),
                    ) {
                        Text(
                            text = "Watching Stats",
                            style = statsTextStyle(20f, tracking = -0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = rangeLinkText,
                            style = statsTextStyle(13f, FontWeight.SemiBold, StatsInkMuted, 0f),
                            modifier = Modifier.padding(bottom = 2.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = Color(0xCC181A22),
                    border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { showPickerSheet = true },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_stopwatch_timer),
                            contentDescription = "Choose period",
                            tint = StatsAccent,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = when (uiState.rangeMode) {
                                StatsRangeMode.ALL_TIME -> "All"
                                StatsRangeMode.WEEK -> "7D"
                                StatsRangeMode.MONTH -> statsMonthShortName(uiState.selectedPeriod.month)
                                StatsRangeMode.YEAR -> "${uiState.selectedPeriod.year}"
                            },
                            style = statsTextStyle(12f, FontWeight.SemiBold, StatsInk, 0f),
                        )
                    }
                }
            }
        }
    }

    if (showPickerSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPickerSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Color(0xFF111113),
            contentColor = StatsInk,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            WatchingPeriodPickerSheet(
                initialMode = uiState.rangeMode,
                initialPeriod = uiState.selectedPeriod,
                firstYear = uiState.firstPlayYear,
                currentYear = uiState.currentYear,
                currentMonth = uiState.currentMonth,
                onApply = { chosenMode, chosenPeriod ->
                    showPickerSheet = false
                    when (chosenMode) {
                        StatsRangeMode.ALL_TIME, StatsRangeMode.WEEK -> viewModel.selectRangeMode(chosenMode)
                        StatsRangeMode.MONTH, StatsRangeMode.YEAR -> viewModel.selectPeriod(chosenPeriod)
                    }
                },
            )
        }
    }
}

@Composable
private fun RangeModePillSwitcher(
    selected: StatsRangeMode,
    onSelect: (StatsRangeMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(StatsCardColor)
            .border(BorderStroke(0.75.dp, StatsCardBorderColor), CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StatsRangeMode.entries.forEach { mode ->
            val active = mode == selected
            val bg by animateColorAsState(
                targetValue = if (active) StatsInk else Color.Transparent,
                animationSpec = tween(durationMillis = 220, easing = MochyMotion.EaseOut),
                label = "range_pill_bg_$mode",
            )
            val fg by animateColorAsState(
                targetValue = if (active) Color.Black else StatsInkSecondary,
                animationSpec = tween(durationMillis = 220, easing = MochyMotion.EaseOut),
                label = "range_pill_fg_$mode",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(bg)
                    .clickable { onSelect(mode) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = mode.label,
                    style = statsTextStyle(
                        size = 13f,
                        weight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                        color = fg,
                        tracking = 0f,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StatsCardBox(
    expandKey: String? = null,
    expanded: MutableMap<String, Boolean>? = null,
    detail: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val open = expandKey != null && expanded?.get(expandKey) == true
    Column(
        modifier = Modifier
            .padding(horizontal = PagePadding, vertical = 7.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(StatsCardColor)
            .border(BorderStroke(0.75.dp, StatsCardBorderColor), RoundedCornerShape(22.dp))
            .then(
                if (expandKey != null && expanded != null) {
                    Modifier.clickable { expanded[expandKey] = !open }
                } else {
                    Modifier
                },
            )
            .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 15.dp),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(end = if (detail != null) 34.dp else 0.dp)) {
                content()
            }
            if (detail != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(26.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(StatsChipBgColor),
                    contentAlignment = Alignment.Center,
                ) {
                    StatsExpandChevron(open = open, sizeDp = 18)
                }
            }
        }
        if (detail != null) {
            AnimatedVisibility(
                visible = open,
                enter = expandVertically(tween(400, easing = StatsEmphasized)) + fadeIn(tween(280, delayMillis = 100)),
                exit = shrinkVertically(tween(300, easing = StatsEmphasized)) + fadeOut(tween(150)),
            ) {
                Column(modifier = Modifier.padding(top = 18.dp, end = 4.dp)) {
                    detail()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TotalWatchCard(
    uiState: StatsUiState,
    expanded: MutableMap<String, Boolean>,
) {
    val totalMs = uiState.summary.totalWatchTimeMs
    val roll = rememberOdometerRoll("${uiState.rangeMode}-${uiState.selectedPeriod}-$totalMs")
    val big = statsTextStyle(50f, tracking = -2.2f)
    val unit = statsTextStyle(21f, tracking = -0.4f)

    val heading = when (uiState.rangeMode) {
        StatsRangeMode.ALL_TIME -> "Total watch time"
        StatsRangeMode.WEEK -> "Last 7 days watch time"
        StatsRangeMode.MONTH -> "${statsMonthFullName(uiState.selectedPeriod.month)} watch time"
        StatsRangeMode.YEAR -> "${uiState.selectedPeriod.year} watch time"
    }

    val totalMinutes = totalMs / 60_000L
    val totalSecs = (totalMs / 1_000L) % 60L

    StatsCardBox(
        expandKey = "total",
        expanded = expanded,
        detail = if (uiState.timelineMs.isNotEmpty()) {
            {
                if (uiState.timelineSubtitle.isNotEmpty()) {
                    Text(
                        text = uiState.timelineSubtitle,
                        style = statsTextStyle(13f, FontWeight.SemiBold, StatsInkMuted, 0f),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                WatchingLine(
                    values = uiState.timelineMs,
                    labelAt = { i -> uiState.timelineAxisLabels.getOrNull(i) },
                    nameOf = { i -> uiState.timelineBucketNames.getOrElse(i) { "" } },
                )
            }
        } else {
            null
        },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.mochy_ic_watch_time),
                contentDescription = null,
                tint = StatsAccent,
                modifier = Modifier.size(16.dp),
            )
            Text(text = heading, style = statsTextStyle(15f))
        }
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            if (totalMinutes > 0L || totalMs == 0L) {
                OdometerWatchText(text = "${totalMinutes / 60L}", style = big, progress = roll)
                Text(text = "h", style = unit, modifier = Modifier.padding(start = 1.dp, bottom = 8.dp))
                Text(text = ":", style = big, modifier = Modifier.padding(horizontal = 2.dp))
                OdometerWatchText(
                    text = (totalMinutes % 60L).toString().padStart(2, '0'),
                    style = big,
                    progress = roll,
                )
                Text(text = "m", style = unit, modifier = Modifier.padding(start = 1.dp, bottom = 8.dp))
            } else {
                OdometerWatchText(text = "$totalSecs", style = big, progress = roll)
                Text(text = "s", style = unit, modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
            }
        }

        val prevMs = uiState.previousTotalMs
        val prevLabel = uiState.previousLabel
        if (prevMs != null && prevLabel != null && prevMs >= 60_000L) {
            val percent = ((totalMs - prevMs) * 100L / prevMs).toInt()
            val comparison = when {
                percent >= 3 -> "+$percent% vs $prevLabel"
                percent <= -3 -> "$percent% vs $prevLabel"
                else -> "About the same as $prevLabel"
            }
            Text(
                text = comparison,
                style = statsTextStyle(
                    size = 13f,
                    weight = FontWeight.SemiBold,
                    color = if (percent >= 3) StatsAccent else StatsInkSecondary,
                    tracking = 0f,
                ),
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        Spacer(Modifier.height(10.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(StatsDividerColor))
        Spacer(Modifier.height(12.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FactChip("${uiState.summary.watchedVideosCount} watched")
            if (uiState.completedVideosCount > 0) {
                FactChip("${uiState.completedVideosCount} completed")
            }
            FactChip("${uiState.summary.uniqueFoldersCount} folders")
            if (uiState.streamCount > 0) {
                FactChip("${uiState.streamCount} streams")
            }
            if (uiState.summary.totalLibrarySize > 0L) {
                FactChip(formatBytes(uiState.summary.totalLibrarySize))
            }
        }
    }
}

@Composable
private fun FactChip(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0xFFD9D9D9)),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = text,
            style = statsTextStyle(13f, FontWeight.SemiBold, StatsInkSecondary, 0f),
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FolderBreakdownCard(
    uiState: StatsUiState,
    expanded: MutableMap<String, Boolean>,
) {
    val totalMs = remember(uiState.folderStats) {
        uiState.folderStats.sumOf { it.watchTimeMs }.coerceAtLeast(1L)
    }
    val slicesData = remember(uiState.folderStats, totalMs) {
        uiState.folderStats.map { f ->
            DonutSliceDatum(
                label = f.folderName,
                valueMs = f.watchTimeMs,
                fraction = (f.watchTimeMs.toFloat() / totalMs).coerceIn(0f, 1f),
            )
        }
    }
    val top = slicesData.firstOrNull() ?: return

    StatsCardBox(
        expandKey = "folders",
        expanded = expanded,
        detail = {
            WatchingRankList(
                rows = uiState.folderStats.take(10).mapIndexed { i, f ->
                    val pct = (f.watchTimeMs * 100f / totalMs).roundToInt()
                    val word = if (f.videoCount == 1) "video" else "videos"
                    WatchingRankRow(
                        title = f.folderName,
                        detail = "$pct% · ${shortWatchDuration(f.watchTimeMs)} · ${f.videoCount} $word",
                        value = f.watchTimeMs,
                        swatch = StatsDonutColors.getOrElse(i) { StatsDonutOther },
                        showMediaSlot = false,
                    )
                },
                circleMedia = true,
            )
        },
    ) {
        Text(text = "Folder breakdown", style = statsTextStyle(15f))
        Text(
            text = top.label,
            style = statsTextStyle(24f, tracking = -0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 14.dp),
        ) {
            CategoryDonut(items = slicesData)
            Box(
                modifier = Modifier
                    .padding(horizontal = 14.dp)
                    .width(34.dp)
                    .height(1.dp)
                    .background(StatsInkSecondary),
            )
            Column {
                Text(
                    text = "${(top.fraction * 100f).roundToInt()}%",
                    style = statsTextStyle(24f),
                )
                Text(
                    text = top.label,
                    style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkSecondary, 0f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Identity never by color alone: top five named under the ring
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            buildDonutSlices(slicesData).take(5).forEachIndexed { i, (_, color) ->
                val name = slicesData.getOrNull(i)?.label ?: return@forEachIndexed
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = name,
                        style = statsTextStyle(11f, FontWeight.Medium, StatsInkMuted, 0f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 140.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatBreakdownCard(
    uiState: StatsUiState,
    expanded: MutableMap<String, Boolean>,
) {
    val top = uiState.formatStats.firstOrNull() ?: return
    val donutItems = remember(uiState.formatStats) {
        uiState.formatStats.map { f ->
            DonutSliceDatum(label = f.label, valueMs = f.watchTimeMs, fraction = f.fraction)
        }
    }

    StatsCardBox(
        expandKey = "formats",
        expanded = expanded,
        detail = {
            WatchingRankList(
                rows = uiState.formatStats.take(8).mapIndexed { i, f ->
                    val word = if (f.videoCount == 1) "video" else "videos"
                    WatchingRankRow(
                        title = f.label,
                        detail = "${(f.fraction * 100f).roundToInt()}% · ${shortWatchDuration(f.watchTimeMs)} · ${f.videoCount} $word",
                        value = f.watchTimeMs,
                        swatch = StatsDonutColors.getOrElse(i) { StatsDonutOther },
                        showMediaSlot = false,
                    )
                },
                circleMedia = true,
            )
            if (uiState.resolutionStats.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Resolutions watched",
                    style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkMuted, 0f),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    uiState.resolutionStats.forEach { res ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(StatsTileBgColor)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = "${res.label} · ${shortWatchDuration(res.watchTimeMs)}",
                                style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkSecondary, 0f),
                            )
                        }
                    }
                }
            }
        },
    ) {
        Text(text = "Formats & quality", style = statsTextStyle(15f))
        Text(
            text = top.label,
            style = statsTextStyle(24f, tracking = -0.8f),
        )
        Spacer(Modifier.height(10.dp))
        // Stacked crisp proportional bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(CircleShape)
                .background(StatsTileBgColor),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            buildDonutSlices(donutItems).forEach { (fraction, color) ->
                if (fraction > 0.01f) {
                    Box(
                        modifier = Modifier
                            .weight(fraction.coerceAtLeast(0.01f))
                            .height(10.dp)
                            .background(color),
                    )
                }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(top = 10.dp),
        ) {
            buildDonutSlices(donutItems).take(5).forEachIndexed { i, (fraction, color) ->
                val name = uiState.formatStats.getOrNull(i)?.label ?: "Other"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = "$name ${(fraction * 100f).roundToInt()}%",
                        style = statsTextStyle(11f, FontWeight.Medium, StatsInkMuted, 0f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TopFolderCard(
    uiState: StatsUiState,
    top: FolderWatchStat,
    expanded: MutableMap<String, Boolean>,
) {
    val word = if (top.videoCount == 1) "video" else "videos"
    StatsCardBox(
        expandKey = "topFolder",
        expanded = expanded,
        detail = {
            WatchingRankList(
                rows = uiState.folderStats.take(10).map { f ->
                    val w = if (f.videoCount == 1) "video" else "videos"
                    WatchingRankRow(
                        title = f.folderName,
                        detail = "${shortWatchDuration(f.watchTimeMs)} · ${f.videoCount} $w",
                        value = f.watchTimeMs,
                        fallbackIconRes = R.drawable.folder_thumb,
                    )
                },
                circleMedia = true,
            )
        },
    ) {
        Text(text = "Favorite folder", style = statsTextStyle(15f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(StatsTileBgColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = StatsAccent,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = top.folderName,
                    style = statsTextStyle(22f, tracking = -0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${shortWatchDuration(top.watchTimeMs)} across ${top.videoCount} $word",
                    style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkMuted, 0f),
                )
            }
        }
    }
}

@Composable
private fun TopVideoCard(
    uiState: StatsUiState,
    top: VideoWatchStat,
    expanded: MutableMap<String, Boolean>,
) {
    val topThumb = top.video.thumbnailPath
    val topFolder = folderDisplayName(top.video.parentPath)
    val completionPart = if (top.video.duration > 0L) {
        " · ${(top.percentWatched * 100f).roundToInt()}% watched"
    } else {
        ""
    }

    StatsCardBox(
        expandKey = "topVideo",
        expanded = expanded,
        detail = {
            WatchingRankList(
                rows = uiState.topVideos.take(10).map { stat ->
                    val folder = folderDisplayName(stat.video.parentPath)
                    val pct = if (stat.video.duration > 0L) " · ${(stat.percentWatched * 100f).roundToInt()}%" else ""
                    val thumb = stat.video.thumbnailPath
                    WatchingRankRow(
                        title = stat.video.name,
                        detail = "${shortWatchDuration(stat.watchTimeMs)}$pct · $folder",
                        value = stat.watchTimeMs,
                        imageModel = thumb,
                        fallbackIconRes = R.drawable.ic_clapperboard_movie,
                    )
                },
                circleMedia = false,
            )
        },
    ) {
        Text(text = "Most watched video", style = statsTextStyle(15f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(StatsTileBgColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = StatsInkMuted,
                    modifier = Modifier.size(30.dp),
                )
                if (!topThumb.isNullOrBlank()) {
                    AsyncImage(
                        model = topThumb,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(78.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    text = top.video.name,
                    style = statsTextStyle(19f, tracking = -0.5f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${shortWatchDuration(top.watchTimeMs)}$completionPart",
                    style = statsTextStyle(12f, FontWeight.SemiBold, StatsAccent, 0f),
                )
                Text(
                    text = topFolder,
                    style = statsTextStyle(12f, FontWeight.Medium, StatsInkMuted, 0f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun WeekdayCard(
    uiState: StatsUiState,
    expanded: MutableMap<String, Boolean>,
) {
    val bestIdx = uiState.weekdayMs.indices.maxByOrNull { uiState.weekdayMs[it] } ?: 0
    val bestMs = uiState.weekdayMs.getOrElse(bestIdx) { 0L }
    val heading = when (uiState.rangeMode) {
        StatsRangeMode.MONTH -> "Biggest day of the week"
        StatsRangeMode.YEAR -> "Peak watching day this year"
        StatsRangeMode.WEEK -> "Most active day this week"
        StatsRangeMode.ALL_TIME -> "Favorite watching day"
    }

    StatsCardBox(
        expandKey = "weekday",
        expanded = expanded,
        detail = {
            WeekdayBars(
                values = uiState.weekdayMs,
                labels = remember { weekdayNarrowLabels() },
                counts = uiState.weekdayCounts,
            )
        },
    ) {
        Text(text = heading, style = statsTextStyle(13f, FontWeight.SemiBold))
        Text(
            text = weekdayFullName(bestIdx),
            style = statsTextStyle(32f, tracking = -1.2f),
            modifier = Modifier.padding(vertical = 2.dp),
        )
        Text(
            text = "Totaling ${formatWatchHoursDecimal(bestMs)}h · ${shortWatchDuration(bestMs)}",
            style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkSecondary, 0f),
        )
    }
}

@Composable
private fun HourCard(
    uiState: StatsUiState,
    expanded: MutableMap<String, Boolean>,
) {
    val bestHour = uiState.hourMs.indices.maxByOrNull { uiState.hourMs[it] } ?: 0
    val bestMs = uiState.hourMs.getOrElse(bestHour) { 0L }
    val heading = when (bestHour) {
        in 5..11 -> "Morning viewer"
        in 12..16 -> "Afternoon viewer"
        in 17..21 -> "Evening viewer"
        else -> "Late-night viewer"
    }

    StatsCardBox(
        expandKey = "hour",
        expanded = expanded,
        detail = {
            WatchingLine(
                values = uiState.hourMs,
                labelAt = { h -> if (h % 6 == 0) formatHourLabel(h) else null },
                nameOf = ::formatHourLabel,
            )
        },
    ) {
        Text(text = heading, style = statsTextStyle(13f, FontWeight.SemiBold))
        Text(
            text = formatHourLabel(bestHour),
            style = statsTextStyle(32f, tracking = -1.2f),
            modifier = Modifier.padding(vertical = 2.dp),
        )
        Text(
            text = "Peak window · ${shortWatchDuration(bestMs)} watched",
            style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkSecondary, 0f),
        )
    }
}

@Composable
private fun HabitsCard(
    uiState: StatsUiState,
    habits: WatchingHabits,
) {
    val avgPerActiveDay = uiState.summary.totalWatchTimeMs / habits.activeDays.coerceAtLeast(1)
    val streakHint = if (habits.currentStreak > 0) {
        "Current streak: ${habits.currentStreak}d"
    } else {
        "Consecutive days"
    }
    val completionValue = uiState.completionRatePercent?.let { "$it%" } ?: "—"
    val completionHint = if (uiState.completedVideosCount > 0) {
        "${uiState.completedVideosCount} finished"
    } else {
        "Of videos with duration"
    }

    StatsCardBox {
        Text(text = "Viewing habits", style = statsTextStyle(15f))
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HabitTile(
                label = "Active days",
                value = "${habits.activeDays} / ${habits.elapsedDays}",
                hint = "Avg ${shortWatchDuration(avgPerActiveDay)}/day",
            )
            HabitTile(
                label = "Longest streak",
                value = if (habits.longestStreak == 1) "1 day" else "${habits.longestStreak} days",
                hint = streakHint,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            HabitTile(
                label = "Completion",
                value = completionValue,
                hint = completionHint,
            )
            HabitTile(
                label = "Biggest day",
                value = shortWatchDuration(habits.biggestDayMs),
                hint = habits.biggestDayLabel,
            )
        }
    }
}

@Composable
private fun RowScope.HabitTile(
    label: String,
    value: String,
    hint: String?,
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .background(StatsTileBgColor)
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        Text(
            text = label,
            style = statsTextStyle(12f, FontWeight.SemiBold, StatsInkMuted, 0f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = statsTextStyle(21f, tracking = -0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(vertical = 2.dp),
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = statsTextStyle(11f, FontWeight.Medium, StatsInkSecondary, 0f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyWatchingStatsCard(
    mode: StatsRangeMode,
    period: StatsPeriod,
    onViewAllTime: () -> Unit,
) {
    val title = when (mode) {
        StatsRangeMode.ALL_TIME -> "No watch history yet"
        StatsRangeMode.WEEK -> "Nothing watched in the last 7 days"
        StatsRangeMode.MONTH -> "Nothing watched in ${statsMonthFullName(period.month)} ${period.year}"
        StatsRangeMode.YEAR -> "Nothing watched in ${period.year}"
    }
    val subtitle = if (mode == StatsRangeMode.ALL_TIME) {
        "Play a local video or stream to build your real watch time charts, folder breakdowns, and streaks."
    } else {
        "No playback matched this time range. Scrub to a highlighted period or switch back to All Time."
    }

    StatsCardBox {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(StatsTileBgColor),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = null,
                    tint = StatsAccent,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = title,
                style = statsTextStyle(18f, tracking = -0.4f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = statsTextStyle(13f, FontWeight.Medium, StatsInkMuted, 0f),
                textAlign = TextAlign.Center,
            )
            if (mode != StatsRangeMode.ALL_TIME) {
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(StatsInk)
                        .clickable(onClick = onViewAllTime)
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "View All Time",
                        style = statsTextStyle(13f, FontWeight.Bold, Color.Black, 0f),
                    )
                }
            }
        }
    }
}

// --- Mochi v10.4.0 Period Picker Sheet with snapping Wheels -----------------------------------

@Stable
private class WatchingPickerState(
    initialMode: StatsRangeMode,
    initialYear: Int,
    initialMonth: Int,
) {
    var mode by mutableStateOf(initialMode)
    var year by mutableIntStateOf(initialYear)
    var month by mutableIntStateOf(initialMonth)
}

@Composable
private fun WatchingPeriodPickerSheet(
    initialMode: StatsRangeMode,
    initialPeriod: StatsPeriod,
    firstYear: Int,
    currentYear: Int,
    currentMonth: Int,
    onApply: (StatsRangeMode, StatsPeriod) -> Unit,
) {
    val state = remember {
        WatchingPickerState(
            initialMode = initialMode,
            initialYear = initialPeriod.year.coerceIn(firstYear.coerceAtMost(currentYear), currentYear),
            initialMonth = initialPeriod.month.coerceIn(1, 12),
        )
    }
    val years = remember(firstYear, currentYear) {
        (minOf(firstYear, currentYear)..currentYear).toList()
    }
    val months = remember(state.year, currentYear, currentMonth) {
        val maxMonth = if (state.year == currentYear) currentMonth else 12
        (1..maxMonth).toList()
    }
    LaunchedEffect(months) {
        if (state.month !in months) {
            state.month = months.last()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 18.dp),
    ) {
        Text(
            text = "Show by",
            style = statsTextStyle(32f, tracking = -1.2f),
        )
        Spacer(Modifier.height(10.dp))

        listOf(
            StatsRangeMode.ALL_TIME to "All Time",
            StatsRangeMode.WEEK to "Last 7 Days",
            StatsRangeMode.MONTH to "By Month",
            StatsRangeMode.YEAR to "By Year",
        ).forEach { (value, label) ->
            val on = state.mode == value
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (on) Color(0xFF3E3E44) else Color(0xFF232326))
                    .then(
                        if (on) {
                            Modifier.border(
                                BorderStroke(1.dp, Color.White.copy(alpha = 0.42f)),
                                RoundedCornerShape(14.dp),
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable { state.mode = value }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD9D9D9)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (on) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF202022)),
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Text(
                    text = label,
                    style = statsTextStyle(16f),
                    modifier = Modifier.weight(1f),
                )
                if (on) {
                    Text(
                        text = "Selected",
                        style = statsTextStyle(12f, FontWeight.SemiBold, StatsAccent, 0f),
                    )
                }
            }
        }

        AnimatedVisibility(visible = state.mode == StatsRangeMode.MONTH || state.mode == StatsRangeMode.YEAR) {
            Column {
                Box(
                    modifier = Modifier
                        .padding(vertical = 16.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF3A3A3E)),
                )
                Text(text = "Year", style = statsTextStyle(28f, tracking = -1.0f))
                PickerWheel(
                    items = years,
                    selected = state.year,
                    label = { "$it" },
                    onSelected = { state.year = it },
                )
            }
        }

        AnimatedVisibility(visible = state.mode == StatsRangeMode.MONTH) {
            Column {
                Text(
                    text = "Month",
                    style = statsTextStyle(28f, tracking = -1.0f),
                    modifier = Modifier.padding(top = 8.dp),
                )
                PickerWheel(
                    items = months,
                    selected = state.month,
                    label = { mm ->
                        val base = statsMonthFullName(mm)
                        if (state.year == currentYear && mm == currentMonth) "$base (Now)" else base
                    },
                    onSelected = { state.month = it },
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(StatsInk)
                .clickable {
                    val chosenPeriod = if (state.mode == StatsRangeMode.YEAR) {
                        StatsPeriod(StatsPeriod.Kind.Year, state.year, 1)
                    } else {
                        StatsPeriod(StatsPeriod.Kind.Month, state.year, state.month)
                    }
                    onApply(state.mode, chosenPeriod)
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Done",
                style = statsTextStyle(17f, FontWeight.Bold, Color.Black, 0f),
            )
        }
    }
}

/** Snapping wheel adapted from Mochi v10.4.0 StatsScreen.kt. */
@Composable
private fun <T> PickerWheel(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelected: (T) -> Unit,
) {
    val rowH = 40.dp
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = items.indexOf(selected).coerceAtLeast(0))
    val fling = rememberSnapFlingBehavior(listState, SnapPosition.Center)
    val density = LocalDensity.current
    val rowPx = with(density) { rowH.toPx() }
    val centre by remember(items) {
        derivedStateOf {
            val first = listState.firstVisibleItemIndex
            (first + if (listState.firstVisibleItemScrollOffset > rowPx / 2f) 1 else 0)
                .coerceIn(0, (items.size - 1).coerceAtLeast(0))
        }
    }
    LaunchedEffect(centre, items) {
        items.getOrNull(centre)?.let { if (it != selected) onSelected(it) }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowH * 5)
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(rowH)
                .border(BorderStroke(1.dp, Color(0xFF7A7A82)), CircleShape),
        )
        LazyColumn(
            state = listState,
            flingBehavior = fling,
            contentPadding = PaddingValues(vertical = rowH * 2),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(items) { i, item ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(rowH)
                        .graphicsLayer {
                            val info = listState.layoutInfo
                            val visible = info.visibleItemsInfo.firstOrNull { it.index == i }
                            val mid = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                            val d = if (visible != null) {
                                abs(visible.offset + visible.size / 2f - mid) / (rowPx * 2.5f)
                            } else {
                                1f
                            }
                            alpha = (1f - d).coerceIn(0.25f, 1f)
                            val k = 1f - 0.12f * d.coerceIn(0f, 1f)
                            scaleX = k
                            scaleY = k
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label(item),
                        style = statsTextStyle(15f, if (i == centre) FontWeight.Bold else FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

private fun createStreamFallbackMedium(state: MediumStateEntity): MediumEntity {
    return MediumEntity(
        uriString = state.uriString,
        path = state.uriString,
        name = resolveStreamFallbackTitle(state.uriString),
        parentPath = CLOUD_STREAMS_FOLDER_PATH,
        modified = state.lastPlayedTime ?: 0L,
        size = 0L,
        width = 0,
        height = 0,
        duration = 0L,
        mediaStoreId = 0L,
    )
}

private fun resolveStreamFallbackTitle(uriString: String): String {
    val parsed = runCatching { Uri.parse(uriString) }.getOrNull()
    val queryTitle = parsed?.let { uri ->
        listOf("name", "title", "filename")
            .firstNotNullOfOrNull { key ->
                runCatching { uri.getQueryParameter(key) }.getOrNull()?.takeIf { it.isNotBlank() }
            }
    }?.let { raw -> runCatching { Uri.decode(raw) }.getOrDefault(raw).trim() }
    if (!queryTitle.isNullOrBlank()) return queryTitle

    val lastSegment = parsed?.lastPathSegment
        ?.let { raw -> runCatching { Uri.decode(raw) }.getOrDefault(raw).trim() }
        ?.takeIf { it.isNotBlank() && !it.equals("stream", ignoreCase = true) }
    if (!lastSegment.isNullOrBlank()) return lastSegment

    return "Streamed Video"
}

private fun folderDisplayName(parentPath: String): String = when {
    parentPath == CLOUD_STREAMS_FOLDER_PATH -> CLOUD_STREAMS_FOLDER_NAME
    else -> parentPath.substringAfterLast('/').ifBlank { parentPath }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    return String.format(Locale.US, "%.1f %s", bytes / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}

@DayNightPreview
@Composable
private fun RangeModePillSwitcherPreview() {
    KryptonPlayerTheme {
        Box(modifier = Modifier.background(StatsCanvasColor).padding(16.dp)) {
            RangeModePillSwitcher(
                selected = StatsRangeMode.MONTH,
                onSelect = {},
            )
        }
    }
}

@DayNightPreview
@Composable
private fun TotalWatchCardPreview() {
    KryptonPlayerTheme {
        val expanded = remember { mutableStateMapOf("total" to true) }
        Box(modifier = Modifier.background(StatsCanvasColor).padding(vertical = 12.dp)) {
            TotalWatchCard(
                uiState = StatsUiState(
                    summary = StatsSummary(
                        totalWatchTimeMs = 3_600_000L * 5 + 18 * 60_000L,
                        watchedVideosCount = 14,
                        totalVideosInLibrary = 42,
                        uniqueFoldersCount = 3,
                        totalLibrarySize = 1024L * 1024L * 1024L * 5L,
                    ),
                    rangeMode = StatsRangeMode.MONTH,
                    timelineMs = listOf(1200000L, 0L, 3600000L, 2400000L, 5400000L, 1800000L, 4200000L),
                    timelineAxisLabels = listOf("1", null, null, null, null, null, "7"),
                    timelineBucketNames = (1..7).map { "Dec $it" },
                    timelineSubtitle = "Every day in December",
                    completedVideosCount = 9,
                ),
                expanded = expanded,
            )
        }
    }
}
