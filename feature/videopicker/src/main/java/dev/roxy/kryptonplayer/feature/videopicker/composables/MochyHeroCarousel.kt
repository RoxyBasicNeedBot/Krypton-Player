/*
 * Home Hero Carousel adapted from Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 *   https://github.com/realidkroo/Mochy-Music
 *   - ui/component/HeroCarousel.kt (exact 527pt Gacha drum geometry, Palette tint wash,
 *     24-step smoothstep shades, HeroScrims formula, 33dp translucent pill, tumbling 5-pip die)
 *   - ui/component/SpeedDialHero.kt (tilted -17° 4x4 cover wall, double chevrons, Summon pill)
 *   - ui/component/CoverTint.kt (Palette darkening stops & fallback gradients)
 *
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package dev.roxy.kryptonplayer.feature.videopicker.composables

import android.content.Context
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.SystemClock
import dev.roxy.kryptonplayer.feature.videopicker.R as PickerR
import androidx.compose.foundation.border
import androidx.compose.runtime.DisposableEffect
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.core.net.toUri
import androidx.palette.graphics.Palette
import coil3.compose.AsyncImage
import coil3.imageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.toBitmap
import dev.roxy.kryptonplayer.core.model.Video
import dev.roxy.kryptonplayer.core.ui.components.press3D
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// Exact Mochy Music v10.4.0 hero pacing, neutral palette & scrim ratios
private val HeroSlideEasing = CubicBezierEasing(0.32f, 0f, 0.15f, 1f)
private const val HeroSlideMillis = 1150
private const val HeroAdvanceMillis = 5500L
private const val HeroDim = 0.36f
private val HeroSectionTuck = 7.dp
private val HeroContentInset = 28.dp
private val HeroPillContent = Color(0xFF2F2F2F)
private val HeroPillFill = Color.White.copy(alpha = 0.64f)
private val HeroLabelColor = Color.White.copy(alpha = 0.69f)
private val HeroLabelStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 16.sp,
    lineHeight = 19.sp,
    letterSpacing = (-0.5).sp,
)
private val HeroTitleStyle = TextStyle(
    fontWeight = FontWeight.Bold,
    fontSize = 24.sp,
    lineHeight = 28.sp,
    letterSpacing = (-0.8).sp,
)
private val SummonTitleStyle = HeroTitleStyle.copy(
    fontSize = 34.sp,
    lineHeight = 36.sp,
    letterSpacing = (-1.1).sp,
)

private const val PageMediaTravel = 0.18f
private const val PageTextTravel = 0.42f

// Exact Mochy Music v10.4.0 Gacha reel geometry (Figma frame 25:1508, 527pt tall hero)
private const val GachaDesignHeight = 527f
private const val GachaItemSize = 187f
private const val GachaFocusSize = 221f
private const val GachaPitch = 207f
private const val GachaFocusGap = 17f
private const val GachaCenterY = 230.5f
private const val GachaOverhang = 28f
private const val GachaCornerRadius = 25f
private const val GachaPointerX = 120f
private const val GachaPointerY = 236f
private const val GachaPointerWidth = 68f
private const val GachaPointerHeight = 75f
private const val GachaMinRollMillis = 3500
private const val GachaMaxRollMillis = 6500
private const val GachaCandidates = 10
private const val TopShadeEnd = 0.44f
private const val BottomShadeStart = 0.56f
private const val IdleStepSeconds = 1f / 30f
private const val IdleWakeMillis = 28L

private val GachaRollEasing = CubicBezierEasing(0.15f, 0.45f, 0.2f, 1f)
private val GachaPointerColor = Color(0xFFF0908D)
private val GachaPipColor = Color(0xFF3C3C3C)

// Exact Mochy Gacha fallback pink & lavender until Palette reads the video thumbnails
private val GachaDefaultTint = GachaTint(light = Color(0xFFDEA0AC), deep = Color(0xFF7C82B4))

// Exact Mochy SpeedDialHero / CoverTint geometry & darkening ratios
private const val TileShare = 0.44f
private const val TileGapShare = 0.05f
private const val TileTilt = -17f
private const val TileColumns = 4
private const val TileRows = 4
private const val GridCenterX = 0.56f
private const val GridCenterY = 0.36f
private val HeroTintDarkening = floatArrayOf(0.30f, 0.45f, 0.60f)
private val SpeedDialFallbackGradient = listOf(Color(0xFF2B1B38), Color(0xFF151521), Color.Black)

private val WashStops = floatArrayOf(0f, 0.5f, 1f)
private val WanderStops = floatArrayOf(0f, 0.5f, 1f)
private val GlowStops = floatArrayOf(0f, 0.45f, 1f)

private sealed interface HeroCard {
    data class Continue(val video: Video) : HeroCard
    data class Summon(val picks: List<Video>) : HeroCard
    data object Gacha : HeroCard
    data object Rewrap : HeroCard
}

private enum class HeroPillKind { Play, Roll, Rolling, Summon, Random, Picking, Rewrap, Share }

/** Exact Mochy GachaSounds: dry wooden tick per cover and chime on winner using SoundPool. */
private class GachaSounds(private val context: Context) {
    private var pool: SoundPool? = null
    private var tickSound = 0
    private var winSound = 0
    @Volatile private var tickLoaded = false
    @Volatile private var winLoaded = false
    private var lastTick = 0L

    fun prepare() {
        if (pool != null) return
        runCatching {
            val created = SoundPool.Builder()
                .setMaxStreams(4)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            created.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    if (sampleId == tickSound) tickLoaded = true
                    if (sampleId == winSound) winLoaded = true
                }
            }
            tickSound = created.load(context, PickerR.raw.gacha_tick, 1)
            winSound = created.load(context, PickerR.raw.gacha_win, 1)
            pool = created
        }
    }

    fun tick() {
        val now = SystemClock.uptimeMillis()
        if (now - lastTick < 28L) return
        lastTick = now
        val p = pool ?: return
        if (tickSound != 0 && tickLoaded) {
            runCatching { p.play(tickSound, 0.55f, 0.55f, 1, 0, 0.94f + Random.nextFloat() * 0.12f) }
        }
    }

    fun win() {
        val p = pool ?: return
        if (winSound != 0 && winLoaded) {
            runCatching { p.play(winSound, 0.80f, 0.80f, 2, 0, 1f) }
        }
    }

    fun release() {
        tickLoaded = false
        winLoaded = false
        runCatching { pool?.release() }
        pool = null
    }
}

@Immutable
private class GachaTint(val light: Color, val deep: Color)

private enum class MochyGachaPhase { Idle, Rolling, Landed }

@Stable
private class MochyGachaState {
    var candidates by mutableStateOf<List<Video>>(emptyList())
    var phase by mutableStateOf(MochyGachaPhase.Idle)
    var result by mutableStateOf<Video?>(null)

    val reel = Animatable(0f)
    val pointerKick = Animatable(0f)
    val landPop = Animatable(1f)
    val burst = Animatable(0f)
    val tints = mutableStateMapOf<Long, GachaTint>()
}

private class UnitShader(private val make: (IntArray) -> Shader) {
    private var cached: Shader? = null
    private var c0 = 0
    private var c1 = 0
    private var c2 = 0

    fun shader(a: Int, b: Int, c: Int, matrix: Matrix): Shader {
        val current = cached
        val shader = if (current != null && a == c0 && b == c1 && c == c2) {
            current
        } else {
            make(intArrayOf(a, b, c)).also {
                cached = it
                c0 = a
                c1 = b
                c2 = c
            }
        }
        shader.setLocalMatrix(matrix)
        return shader
    }
}

/**
 * Mochy Music v10.4.0 Home Hero Carousel adapted for Krypton Player:
 * - Card 0: Continue Watching (full-bleed cover, exact Mochi HeroScrims, neutral typography & monochrome progress)
 * - Card 1: Summon Quick Picks (SpeedDialHero tilted -17° 4x4 cover wall over Palette-extracted tint + quick-launch sheet)
 * - Card 2: Gacha here! / Random plays (exact 527pt 3D cylindrical drum reel, dynamic Palette wash, coral pointer kickback,
 *   24-step smoothstep shades, tumbling 5-pip die, and stays on "You got" so user can tap Play or Roll again)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MochyHeroCarousel(
    videos: List<Video>,
    onVideoClick: (Uri) -> Unit,
    modifier: Modifier = Modifier,
    topInsetPadding: Dp = 0.dp,
) {
    if (videos.isEmpty()) return

    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // Exact Mochi HeroHeightFraction (0.60f of viewport) with bottom tuck into the first Home section.
    val heroHeightDp: Dp = (screenHeight * 0.60f).coerceIn(360.dp, 580.dp) + (topInsetPadding * 0.35f)

    val playableVideos = remember(videos) { videos.filter { it.playableUri() != null } }
    val sourceVideos = if (playableVideos.isNotEmpty()) playableVideos else videos

    val lastPlayed = remember(sourceVideos) {
        sourceVideos.filter { it.lastPlayedAt != null }.maxByOrNull { it.lastPlayedAt?.time ?: 0L }
            ?: sourceVideos.first()
    }
    val quickPicks = remember(sourceVideos) {
        sourceVideos.sortedWith(
            compareByDescending<Video> { it.lastPlayedAt?.time ?: 0L }
                .thenByDescending { it.playedPercentage.coerceIn(0f, 1f) }
                .thenByDescending { it.dateModified },
        ).distinctBy { it.id }.take(18)
    }
    val cards = remember(lastPlayed, quickPicks) {
        buildList {
            add(HeroCard.Continue(lastPlayed))
            if (quickPicks.size >= 3) add(HeroCard.Summon(quickPicks))
            if (quickPicks.size >= 2) add(HeroCard.Gacha)
            add(HeroCard.Rewrap)
        }
    }

    val isSingleItem = cards.size == 1
    val pagerState = rememberPagerState(
        initialPage = if (isSingleItem) 0 else (Int.MAX_VALUE / 2) - ((Int.MAX_VALUE / 2) % cards.size),
        pageCount = { if (isSingleItem) 1 else Int.MAX_VALUE },
    )

    val isDragged by pagerState.interactionSource.collectIsDraggedAsState()
    var userSwipe by remember { mutableStateOf(false) }
    LaunchedEffect(isDragged) { if (isDragged) userSwipe = true }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.collect { inProgress ->
            if (!inProgress) userSwipe = false
        }
    }
    val wipeCurveState = animateFloatAsState(
        targetValue = if (userSwipe) 1f else 0f,
        animationSpec = tween(260),
        label = "heroWipeCurve",
    )

    val context = LocalContext.current
    val gacha = remember { MochyGachaState() }
    val sounds = remember { GachaSounds(context.applicationContext) }
    DisposableEffect(sounds) { onDispose { sounds.release() } }
    var showQuickPicksSheet by remember { mutableStateOf(false) }
    var activeRecapMode by remember { mutableStateOf<RecapStoryMode?>(null) }
    var showRewrapCardSheet by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(sourceVideos) {
        if (gacha.phase != MochyGachaPhase.Idle) return@LaunchedEffect
        val unique = sourceVideos.distinctBy { it.id }
        if (gacha.candidates.isEmpty() || (gacha.candidates.size < GachaCandidates && unique.size > gacha.candidates.size)) {
            gacha.candidates = unique.shuffled().take(GachaCandidates)
        }
    }

    // Pointer kickback, tick audio & haptic tick for every cover passing the coral pointer
    LaunchedEffect(gacha) {
        var lastBuzz = 0L
        snapshotFlow { gacha.reel.value.roundToInt() }
            .drop(1)
            .collect {
                if (gacha.phase != MochyGachaPhase.Rolling) return@collect
                sounds.tick()
                val now = SystemClock.uptimeMillis()
                if (now - lastBuzz >= 45L) {
                    lastBuzz = now
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                launch {
                    gacha.pointerKick.snapTo(1f)
                    gacha.pointerKick.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = 900f))
                }
            }
    }

    fun rollGacha() {
        if (gacha.phase == MochyGachaPhase.Rolling || gacha.candidates.size < 2) return
        scope.launch {
            gacha.phase = MochyGachaPhase.Rolling
            sounds.prepare()
            try {
                gacha.candidates = refreshHiddenCandidates(gacha, sourceVideos)
                val candidates = gacha.candidates
                val count = candidates.size
                val winner = Random.nextInt(count)
                val duration = Random.nextInt(GachaMinRollMillis, GachaMaxRollMillis + 1)
                val start = gacha.reel.value.roundToInt()
                gacha.reel.snapTo(start.toFloat())
                val spins = count * (2 + duration / 2500)
                val landing = start + spins + (winner - (start + spins)).mod(count)
                gacha.reel.animateTo(landing.toFloat(), tween(duration, easing = GachaRollEasing))

                val won = candidates[winner]
                gacha.result = won
                gacha.phase = MochyGachaPhase.Landed
                sounds.win()
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                launch {
                    gacha.landPop.snapTo(1f)
                    gacha.landPop.animateTo(1.1f, tween(120))
                    gacha.landPop.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = 320f))
                }
                launch {
                    gacha.burst.snapTo(0.001f)
                    gacha.burst.animateTo(1f, tween(1100, easing = CubicBezierEasing(0.2f, 0.7f, 0.3f, 1f)))
                    gacha.burst.snapTo(0f)
                }
                // Brief beat so user sees "You got <title>", win pop & burst ring before launching player
                delay(520L)
                won.playableUri()?.let(onVideoClick)
            } finally {
                if (gacha.phase == MochyGachaPhase.Rolling) gacha.phase = MochyGachaPhase.Idle
            }
        }
    }

    val latestRoll = rememberUpdatedState { rollGacha() }
    val onRoll = remember { { latestRoll.value() } }

    // Auto-advance (waits twice as long on Gacha while idle; pauses after landing or while dragging/rolling)
    if (!isSingleItem) {
        LaunchedEffect(pagerState, cards.size, isDragged, gacha.phase) {
            if (isDragged || gacha.phase == MochyGachaPhase.Rolling) return@LaunchedEffect
            while (true) {
                val activeCard = cards[pagerState.currentPage.mod(cards.size)]
                val onGacha = activeCard is HeroCard.Gacha
                if (onGacha && gacha.phase != MochyGachaPhase.Idle) return@LaunchedEffect
                delay(if (onGacha) HeroAdvanceMillis * 2 else HeroAdvanceMillis)
                if (gacha.phase == MochyGachaPhase.Rolling) continue
                pagerState.animateScrollToPage(
                    pagerState.currentPage + 1,
                    animationSpec = tween(HeroSlideMillis, easing = HeroSlideEasing),
                )
            }
        }
    }

    if (showQuickPicksSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showQuickPicksSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF0E0E10),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        ) {
            QuickPicksSheetContent(
                picks = quickPicks,
                sounds = sounds,
                onVideoClick = { video ->
                    showQuickPicksSheet = false
                    video.playableUri()?.let(onVideoClick)
                },
                onOpenMonthlyRewind = {
                    showQuickPicksSheet = false
                    activeRecapMode = RecapStoryMode.MONTHLY
                },
                onOpenRewrap2026 = {
                    showQuickPicksSheet = false
                    activeRecapMode = RecapStoryMode.REWRAP_2026
                },
            )
        }
    }

    activeRecapMode?.let { mode ->
        val recapStats = remember(videos, mode) { computeKryptonRecapStats(videos, mode) }
        MochyRecapStoryDialog(
            stats = recapStats,
            onPlayVideo = { video -> video.playableUri()?.let(onVideoClick) },
            onDismiss = { activeRecapMode = null },
        )
    }

    if (showRewrapCardSheet) {
        val rewrapStats = remember(videos) { computeKryptonRecapStats(videos, RecapStoryMode.REWRAP_2026) }
        MochyRewrapCardSheet(
            stats = rewrapStats,
            onDismiss = { showRewrapCardSheet = false },
        )
    }

    Box(
        modifier = modifier
            .heroTuck()
            .fillMaxWidth()
            .height(heroHeightDp)
            .background(Color.Black)
            .clipToBounds(),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isSingleItem && gacha.phase != MochyGachaPhase.Rolling,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val card = cards[page.mod(cards.size)]
            val pageOffsetProvider: () -> Float = {
                (page - pagerState.currentPage) - pagerState.currentPageOffsetFraction
            }
            when (card) {
                is HeroCard.Continue -> {
                    ContinuePage(
                        video = card.video,
                        pageOffset = pageOffsetProvider,
                        wipeCurve = { wipeCurveState.value },
                        onPlayClick = { card.video.playableUri()?.let(onVideoClick) },
                    )
                }
                is HeroCard.Summon -> {
                    SummonQuickPicksPage(
                        picks = card.picks,
                        pageOffset = pageOffsetProvider,
                        wipeCurve = { wipeCurveState.value },
                        onSummonClick = { showQuickPicksSheet = true },
                    )
                }
                HeroCard.Gacha -> {
                    GachaPage(
                        state = gacha,
                        pageOffset = pageOffsetProvider,
                        wipeCurve = { wipeCurveState.value },
                        onShown = { sounds.prepare() },
                        onRoll = onRoll,
                        onPlayResult = {
                            gacha.result?.playableUri()?.let(onVideoClick)
                        },
                    )
                }
                HeroCard.Rewrap -> {
                    RewrapHeroPage(
                        covers = quickPicks.take(4).mapNotNull { it.thumbnailModel() },
                        year = 2026,
                        pageOffset = pageOffsetProvider,
                        wipeCurve = { wipeCurveState.value },
                        onView = { activeRecapMode = RecapStoryMode.REWRAP_2026 },
                        onShare = { showRewrapCardSheet = true },
                    )
                }
            }
        }
    }
}

/** Card 0: Continue Watching with Mochi exact HeroScrims, neutral typography & monochrome progress bar */
@Composable
private fun ContinuePage(
    video: Video,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    onPlayClick: () -> Unit,
) {
    val context = LocalContext.current
    val prettyTitle = remember(video) {
        video.displayName.takeIf { it.isNotBlank() } ?: File(video.path).nameWithoutExtension
    }
    val model = remember(video) {
        video.artworkUri?.takeIf { it.isNotBlank() }
            ?: video.uriString.takeIf { it.isNotBlank() }
            ?: video.path
    }
    val labelText = if (video.lastPlayedAt != null) "Continue" else "Ready to watch"

    MochyPageFrame(pageOffset = pageOffset, curve = wipeCurve) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(model)
                .crossfade(300)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .mochyMediaDrift(pageOffset),
        )

        MochyHeroScrims()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochyTextDrift(pageOffset),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = HeroContentInset, end = HeroContentInset, bottom = 64.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = labelText,
                        style = HeroLabelStyle,
                        color = HeroLabelColor,
                        maxLines = 1,
                    )
                    if (video.formattedDuration.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "· ${video.formattedDuration}",
                            style = HeroLabelStyle.copy(fontWeight = FontWeight.Medium, fontSize = 14.sp),
                            color = Color.White.copy(alpha = 0.52f),
                            maxLines = 1,
                        )
                    }
                }

                Spacer(Modifier.height(3.dp))

                Text(
                    text = prettyTitle,
                    style = HeroTitleStyle,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                if (video.playedPercentage in 0.01f..0.99f && video.lastPlayedAt != null) {
                    Spacer(Modifier.height(9.dp))
                    LinearProgressIndicator(
                        progress = { video.playedPercentage },
                        modifier = Modifier
                            .fillMaxWidth(0.54f)
                            .height(3.dp)
                            .clip(CircleShape),
                        color = Color.White.copy(alpha = 0.88f),
                        trackColor = Color.White.copy(alpha = 0.22f),
                    )
                }

                Spacer(Modifier.height(12.dp))

                MochyHeroPill(
                    kind = HeroPillKind.Play,
                    label = "Play",
                    onClick = onPlayClick,
                )
            }
        }
    }
}

/** Card 1: Mochy SpeedDialHero adapted as "Summon quick picks" (tilted -17° 4x4 cover wall over Palette tint) */
@Composable
private fun SummonQuickPicksPage(
    picks: List<Video>,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    onSummonClick: () -> Unit,
) {
    val context = LocalContext.current
    val tintSources = remember(picks) { picks.take(2).mapNotNull { it.thumbnailModel() } }
    var readStops by remember(tintSources) { mutableStateOf<List<Color>>(emptyList()) }

    LaunchedEffect(tintSources) {
        if (tintSources.isEmpty()) return@LaunchedEffect
        val loaded = withContext(Dispatchers.IO) {
            tintSources.mapNotNull { src -> extractDarkCoverTint(context, src) }
        }
        if (loaded.isNotEmpty()) readStops = loaded
    }

    val topColor by animateColorAsState(
        targetValue = readStops.getOrNull(0)?.let {
            Color(ColorUtils.blendARGB(it.toArgb(), android.graphics.Color.BLACK, HeroTintDarkening[0]))
        } ?: SpeedDialFallbackGradient[0],
        animationSpec = tween(700),
        label = "summonTintTop",
    )
    val midColor by animateColorAsState(
        targetValue = readStops.getOrNull(1)?.let {
            Color(ColorUtils.blendARGB(it.toArgb(), android.graphics.Color.BLACK, HeroTintDarkening[1]))
        } ?: SpeedDialFallbackGradient[1],
        animationSpec = tween(700),
        label = "summonTintMid",
    )
    val botColor by animateColorAsState(
        targetValue = readStops.getOrNull(0)?.let {
            Color(ColorUtils.blendARGB(it.toArgb(), android.graphics.Color.BLACK, HeroTintDarkening[2]))
        } ?: SpeedDialFallbackGradient[2],
        animationSpec = tween(700),
        label = "summonTintBot",
    )

    MochyPageFrame(pageOffset = pageOffset, curve = wipeCurve) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSummonClick,
                )
                .mochyMediaDrift(pageOffset)
                .drawBehind {
                    drawRect(Brush.verticalGradient(listOf(topColor, midColor, botColor)))
                },
        ) {
            SummonTiltedCoverGrid(picks = picks)
        }

        MochyHeroScrims()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochyTextDrift(pageOffset),
        ) {
            SummonChevrons(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 92.dp)
                    .offset(x = 18.dp),
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = HeroContentInset, end = HeroContentInset, bottom = 64.dp),
            ) {
                Text(
                    text = "Summon\nquick picks",
                    style = SummonTitleStyle,
                    color = Color.White,
                    maxLines = 2,
                )
                Spacer(Modifier.height(12.dp))
                MochyHeroPill(
                    kind = HeroPillKind.Summon,
                    label = "Summon",
                    onClick = onSummonClick,
                )
            }
        }
    }
}

@Composable
private fun SummonTiltedCoverGrid(picks: List<Video>) {
    if (picks.isEmpty()) return
    val blank = remember { ColorPainter(Color(0xFF20222A)) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val tile = maxWidth * TileShare
        val gap = maxWidth * TileGapShare
        val gridWidth = tile * TileColumns + gap * (TileColumns - 1)
        val gridHeight = tile * TileRows + gap * (TileRows - 1)
        val shape = RoundedCornerShape(tile * 0.14f)

        Column(
            verticalArrangement = Arrangement.spacedBy(gap),
            modifier = Modifier
                .requiredSize(gridWidth, gridHeight)
                .offset(
                    x = maxWidth * (GridCenterX - 0.5f),
                    y = maxHeight * (GridCenterY - 0.5f),
                )
                .graphicsLayer { rotationZ = TileTilt },
        ) {
            repeat(TileRows) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    repeat(TileColumns) { col ->
                        val video = picks[(row * TileColumns + col + row) % picks.size]
                        AsyncImage(
                            model = video.thumbnailModel(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            placeholder = blank,
                            error = blank,
                            fallback = blank,
                            modifier = Modifier
                                .size(tile)
                                .clip(shape),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SummonChevrons(modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier
            .size(width = 96.dp, height = 60.dp)
            .drawWithCache {
                val stroke = Stroke(width = 11.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val brush = Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.42f),
                    1f to Color.White.copy(alpha = 0.08f),
                )
                val arm = size.height / 2f - stroke.width
                val reach = arm * 0.8f
                val chevrons = Path().apply {
                    listOf(size.width * 0.3f, size.width * 0.72f).forEach { tipX ->
                        moveTo(tipX - reach, size.height / 2f - arm)
                        lineTo(tipX, size.height / 2f)
                        lineTo(tipX - reach, size.height / 2f + arm)
                    }
                }
                onDrawBehind { drawPath(chevrons, brush, style = stroke) }
            },
    )
}

/** Card 2: Exact Mochy 527pt Gacha 3D Drum Reel, Palette Wash, 24-Step Shades, Coral Pointer & Stay-On-Win UX */
@Composable
private fun GachaPage(
    state: MochyGachaState,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    onShown: () -> Unit,
    onRoll: () -> Unit,
    onPlayResult: () -> Unit,
) {
    val context = LocalContext.current
    val rolling = state.phase == MochyGachaPhase.Rolling
    val result = state.result
    val candidates = state.candidates
    val landed = result != null && !rolling

    // Preload Gacha tick/win audio as soon as the card appears so the first Roll clicks immediately
    LaunchedEffect(Unit) { onShown() }

    // Sample Palette light & deep tint from each candidate thumbnail (runs once per video ID)
    LaunchedEffect(candidates) {
        candidates.forEach { video ->
            if (video.id in state.tints) return@forEach
            val src = video.thumbnailModel() ?: return@forEach
            extractGachaTint(context, src)?.let { state.tints[video.id] = it }
        }
    }

    val light = remember { mutableStateOf(GachaDefaultTint.light) }
    val deep = remember { mutableStateOf(GachaDefaultTint.deep) }
    val clock = remember { mutableFloatStateOf(0f) }
    val speed = remember { mutableFloatStateOf(0f) }

    // Frame-synced clock matching Mochi HeroCarousel.kt (stops updating offscreen)
    LaunchedEffect(state) {
        var lastNanos = 0L
        var lastReel = state.reel.value
        var idleTime = 0f
        var wasBusy = false
        while (isActive) {
            if (abs(pageOffset()) >= 0.999f) {
                lastNanos = 0L
                snapshotFlow { abs(pageOffset()) < 0.999f }.first { it }
                continue
            }
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((now - lastNanos) / 1e9f).coerceIn(0f, 0.1f)
                lastNanos = now
                val reel = state.reel.value
                val count = state.candidates.size
                val instant = abs(reel - lastReel) / dt.coerceAtLeast(1e-3f)
                speed.floatValue += (instant - speed.floatValue) * (1f - exp(-dt / 0.12f))
                lastReel = reel

                val target = if (count == 0) {
                    GachaDefaultTint
                } else {
                    val base = floor(reel).toInt()
                    val between = reel - base
                    val from = state.tints[state.candidates[base.mod(count)].id] ?: GachaDefaultTint
                    val to = state.tints[state.candidates[(base + 1).mod(count)].id] ?: from
                    GachaTint(lerp(from.light, to.light, between), lerp(from.deep, to.deep, between))
                }
                val busy = speed.floatValue > 0.05f || state.burst.value > 0f
                idleTime += dt
                if (busy || idleTime >= IdleStepSeconds) {
                    val step = if (busy) dt else idleTime
                    idleTime = 0f
                    val follow = 1f - exp(-step / 0.22f)
                    light.value = settleColor(light.value, target.light, follow)
                    deep.value = settleColor(deep.value, target.deep, follow)
                    clock.floatValue += step
                }
                wasBusy = busy
            }
            if (!wasBusy) delay(IdleWakeMillis)
        }
    }

    MochyPageFrame(pageOffset = pageOffset, curve = wipeCurve) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .mochyMediaDrift(pageOffset),
        ) {
            val unit = maxHeight / GachaDesignHeight
            val focus = unit * GachaFocusSize
            val coverShape = RoundedCornerShape(unit * GachaCornerRadius)
            val count = candidates.size

            // Dynamic swaying wash + wandering left light + breathing glow behind big cover + win flare ring
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val focusPx = focus.toPx()
                        val overhangPx = (unit * GachaOverhang).toPx()
                        val glowX = w + overhangPx - focusPx / 2f
                        val glowY = (unit * GachaCenterY).toPx()
                        val washPaint = Paint().apply { isDither = true }
                        val wanderPaint = Paint().apply { isDither = true }
                        val glowPaint = Paint().apply { isDither = true }
                        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
                        val wash = UnitShader { colors -> LinearGradient(0f, 0f, 1f, 0f, colors, WashStops, Shader.TileMode.CLAMP) }
                        val wander = UnitShader { colors -> RadialGradient(0f, 0f, 1f, colors, WanderStops, Shader.TileMode.CLAMP) }
                        val glow = UnitShader { colors -> RadialGradient(0f, 0f, 1f, colors, GlowStops, Shader.TileMode.CLAMP) }
                        val matrix = Matrix()
                        val values = FloatArray(9)
                        onDrawBehind {
                            val lit = light.value
                            val dark = deep.value
                            val t = clock.floatValue
                            val rush = (speed.floatValue / 30f).coerceIn(0f, 1f)
                            val win = state.burst.value
                            drawIntoCanvas { canvas ->
                                val native = canvas.nativeCanvas
                                val sway = sin(t * 0.35f) * w * 0.12f
                                val x0 = w * 0.85f + sway
                                val dx = (w * 0.15f - sway) - x0
                                val dy = h
                                values[0] = dx; values[1] = -dy; values[2] = x0
                                values[3] = dy; values[4] = dx; values[5] = 0f
                                values[6] = 0f; values[7] = 0f; values[8] = 1f
                                matrix.setValues(values)
                                washPaint.shader = wash.shader(
                                    lerp(dark, lit, 0.55f).toArgb(),
                                    lerp(dark, lit, 0.22f).toArgb(),
                                    dark.toArgb(),
                                    matrix,
                                )
                                native.drawRect(0f, 0f, w, h, washPaint)

                                val wanderX = w * (0.18f + 0.08f * sin(t * 0.23f))
                                val wanderY = h * (0.55f + 0.1f * sin(t * 0.31f + 1.3f))
                                val wanderR = w * 0.7f
                                matrix.setScale(wanderR, wanderR)
                                matrix.postTranslate(wanderX, wanderY)
                                wanderPaint.shader = wander.shader(
                                    lit.copy(alpha = 0.32f).toArgb(),
                                    lit.copy(alpha = 0.10f).toArgb(),
                                    Color.Transparent.toArgb(),
                                    matrix,
                                )
                                native.drawCircle(wanderX, wanderY, wanderR, wanderPaint)

                                val breathe = 0.05f * sin(t * 1.4f)
                                val flare = if (win > 0f) sin(win * PI.toFloat()) * 0.55f else 0f
                                val glowR = focusPx * (1.05f + breathe + rush * 0.35f + flare)
                                val glowY2 = glowY + sin(t * 0.8f) * focusPx * 0.04f
                                val glowCore = (0.75f + rush * 0.20f).coerceAtMost(1f)
                                matrix.setScale(glowR, glowR)
                                matrix.postTranslate(glowX, glowY2)
                                glowPaint.shader = glow.shader(
                                    lit.copy(alpha = glowCore).toArgb(),
                                    lit.copy(alpha = 0.32f).toArgb(),
                                    Color.Transparent.toArgb(),
                                    matrix,
                                )
                                native.drawCircle(glowX, glowY2, glowR, glowPaint)

                                if (win > 0f && win < 1f) {
                                    ringPaint.color = lerp(lit, Color.White, 0.5f).copy(alpha = (1f - win) * 0.9f).toArgb()
                                    ringPaint.strokeWidth = (1f - win) * 10.dp.toPx() + 1.dp.toPx()
                                    native.drawCircle(glowX, glowY, focusPx * (0.55f + win * 1.1f), ringPaint)
                                }
                            }
                        }
                    },
            )

            // 3D cylindrical drum reel covers anchored to the right edge (with stable key(video.id))
            val blankCover = remember { ColorPainter(Color(0xFF20222A)) }
            candidates.forEachIndexed { index, video ->
                key(video.id) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(video.thumbnailModel())
                            .crossfade(200)
                            .build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        placeholder = blankCover,
                        error = blankCover,
                        fallback = blankCover,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = unit * GachaOverhang, y = unit * GachaCenterY - focus / 2)
                            .size(focus)
                            .graphicsLayer {
                                val d = reelDistance(index, state.reel.value, count)
                                val near = (1f - abs(d)).coerceIn(0f, 1f)
                                val popped = if (near > 0.5f) state.landPop.value else 1f
                                val scale = (GachaItemSize + (GachaFocusSize - GachaItemSize) * near) / GachaFocusSize * popped
                                val stretch = 1f + (speed.floatValue / 120f).coerceAtMost(0.1f)
                                scaleX = scale
                                scaleY = scale * stretch
                                transformOrigin = TransformOrigin(1f, 0.5f)
                                val slots = d * GachaPitch + GachaFocusGap * d.coerceIn(-1f, 1f)
                                translationY = slots * unit.toPx()
                                rotationX = (-d * 18f).coerceIn(-50f, 50f)
                                cameraDistance = 14f * density
                                alpha = (2.7f - abs(d)).coerceIn(0f, 1f)
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                                shape = coverShape
                                clip = true
                            },
                    )
                }
            }

            // 24-step smoothstep top & bottom shades over the reel (zero gradient banding)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer()
                    .drawWithCache {
                        val h = size.height
                        val shadePaint = Paint().apply { isDither = true }
                        val top = easedShade(h) { y ->
                            val s = smoothstep(0f, TopShadeEnd, y)
                            0.85f * (1f - s) * (1f - s)
                        }
                        val bottom = easedShade(h) { y -> smoothstep(BottomShadeStart, 1f, y) }
                        onDrawBehind {
                            drawIntoCanvas { canvas ->
                                shadePaint.shader = top
                                canvas.nativeCanvas.drawRect(0f, 0f, size.width, h * TopShadeEnd, shadePaint)
                                shadePaint.shader = bottom
                                canvas.nativeCanvas.drawRect(0f, h * BottomShadeStart, size.width, h, shadePaint)
                            }
                        }
                    },
            )

            // Coral pointer with kickback on every cover pass + pop on win
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = GachaPointerColor,
                modifier = Modifier
                    .offset(
                        x = unit * (GachaPointerX - GachaPointerWidth / 2f),
                        y = unit * (GachaPointerY - GachaPointerHeight / 2f),
                    )
                    .size(width = unit * GachaPointerWidth, height = unit * GachaPointerHeight)
                    .graphicsLayer {
                        val kick = state.pointerKick.value
                        translationX = -kick * 7.dp.toPx()
                        rotationZ = -kick * 9f
                        val win = state.burst.value
                        val pop = if (win > 0f) 1f + 0.18f * sin(win * PI.toFloat()) else 1f
                        scaleX = pop
                        scaleY = pop
                    },
            )

            // Tapping the big focused cover rolls when idle or plays the winner once landed
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = unit * GachaOverhang, y = unit * GachaCenterY - focus / 2)
                    .size(focus)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = !rolling,
                        onClick = { if (landed) onPlayResult() else onRoll() },
                    ),
            )
        }

        // Neutral editorial text & Mochi translucent pills (Play + Roll again once landed!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochyTextDrift(pageOffset),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = HeroContentInset, end = HeroContentInset, bottom = 64.dp),
            ) {
                Text(
                    text = if (landed) "You got" else "Gacha here!",
                    style = HeroLabelStyle,
                    color = HeroLabelColor,
                    maxLines = 1,
                )
                AnimatedContent(
                    targetState = if (landed) result?.displayName.orEmpty().ifBlank { "Random plays" } else "Random plays",
                    transitionSpec = { heroLabelSwap() },
                    label = "gachaTitle",
                ) { titleText ->
                    Text(
                        text = titleText,
                        style = HeroTitleStyle,
                        color = Color.White,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    if (landed) {
                        MochyHeroPill(
                            kind = HeroPillKind.Play,
                            label = "Play",
                            onClick = onPlayResult,
                        )
                    }
                    MochyHeroPill(
                        kind = if (rolling) HeroPillKind.Rolling else HeroPillKind.Roll,
                        label = when {
                            rolling -> "rolling!!"
                            landed -> "Roll again"
                            else -> "roll!!"
                        },
                        enabled = !rolling,
                        onClick = onRoll,
                    )
                }
            }
        }
    }
}

// Exact Mochy RewrapHero.kt teal-to-peach wash & staircase geometry
private val RewrapYearBrush = Brush.linearGradient(
    listOf(Color(0xFFA9E1E6).copy(alpha = 0.92f), Color(0xFFE6B07A).copy(alpha = 0.78f)),
)
private val RewrapStairSteps = arrayOf(
    floatArrayOf(0.90f, 0.23f),
    floatArrayOf(0.75f, 0.33f),
    floatArrayOf(0.55f, 0.45f),
    floatArrayOf(0.38f, 0.58f),
)
private const val RewrapStairShare = 0.62f

@Composable
private fun RewrapHeroPage(
    covers: List<String>,
    year: Int,
    pageOffset: () -> Float,
    wipeCurve: () -> Float,
    onView: () -> Unit,
    onShare: () -> Unit,
) {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = -1L
        while (isActive) {
            if (abs(pageOffset()) >= 0.999f) {
                last = -1L
                snapshotFlow { abs(pageOffset()) < 0.999f }.first { it }
                continue
            }
            withInfiniteAnimationFrameNanos { now ->
                if (last >= 0L) time.floatValue += ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
            }
        }
    }
    val seconds = { time.floatValue }
    val density = LocalDensity.current

    MochyPageFrame(pageOffset = pageOffset, curve = wipeCurve) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onView,
                )
                .mochyMediaDrift(pageOffset),
        ) {
            val w = maxWidth
            val h = maxHeight
            val yearStyle = remember(w) {
                TextStyle(
                    fontFamily = RewrapInterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = with(density) { (w * 0.78f).toSp() },
                    letterSpacing = (-0.06).em,
                    brush = RewrapYearBrush,
                )
            }
            RewrapFluidBackdrop(
                palette = { RewrapFluidPalette.RewrapHero },
                seconds = seconds,
                modifier = Modifier.fillMaxSize(),
            )
            BasicText(
                text = (year % 100).toString().padStart(2, '0'),
                style = yearStyle,
                softWrap = false,
                overflow = TextOverflow.Visible,
                modifier = Modifier
                    .offset(x = -w * 0.07f, y = h * 0.25f - w * 0.2f)
                    .graphicsLayer {
                        val t = seconds()
                        translationX = sin(t * 0.22f) * 6.dp.toPx()
                        alpha = rwSmoothSeg(t, 0f, 0.9f)
                    },
            )
            val stair = w * RewrapStairShare
            val shape = remember(stair) { RoundedCornerShape(stair * 0.12f) }
            val blank = remember { ColorPainter(Color(0xFFD9D9D9)) }
            RewrapStairSteps.forEachIndexed { k, step ->
                AsyncImage(
                    model = covers.getOrNull(k % covers.size.coerceAtLeast(1)),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    placeholder = blank,
                    error = blank,
                    fallback = blank,
                    modifier = Modifier
                        .offset(x = w * step[0], y = h * step[1])
                        .requiredSize(stair)
                        .graphicsLayer {
                            val t = seconds()
                            val e = rwSmoothSeg(t, 0.15f + 0.12f * k, 1.15f + 0.12f * k)
                            alpha = e
                            translationX = (1f - e) * 40.dp.toPx()
                            translationY = (1f - e) * 30.dp.toPx() + sin(t * 0.6f + k * 1.1f) * 3.dp.toPx()
                        }
                        .clip(shape),
                )
            }
        }

        MochyHeroScrims()

        Box(
            modifier = Modifier
                .fillMaxSize()
                .mochyTextDrift(pageOffset),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = HeroContentInset, end = HeroContentInset, bottom = 64.dp),
            ) {
                Text(
                    text = "Your yearly\nrewrap is here",
                    style = HeroTitleStyle,
                    color = Color.White,
                    maxLines = 2,
                )
                Spacer(Modifier.height(11.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    MochyHeroPill(
                        kind = HeroPillKind.Rewrap,
                        label = "View",
                        onClick = onView,
                    )
                    MochyHeroPill(
                        kind = HeroPillKind.Share,
                        label = "Share",
                        onClick = onShare,
                    )
                }
            }
        }
    }
}

/**
 * Exact Mochy SpeedDialSheet adapted for Krypton Player:
 * - Profile avatar header + bold "Quick picks" + working Random hopping roulette pill (with tick/win audio!)
 * - Peeking HorizontalPager of 3x3 rounded dark pages (`TilesPerPage = 9`)
 * - Quick chips for Monthly Rewind & 2026 Rewrap stories
 */
@Composable
private fun QuickPicksSheetContent(
    picks: List<Video>,
    sounds: GachaSounds,
    onVideoClick: (Video) -> Unit,
    onOpenMonthlyRewind: () -> Unit,
    onOpenRewrap2026: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val blank = remember { ColorPainter(Color(0xFF1F2026)) }

    val profilePicUri = remember(context) {
        runCatching {
            context.getSharedPreferences("krypton_profile_prefs", Context.MODE_PRIVATE)
                .getString("profile_pic_uri", null)
        }.getOrNull()
    }

    val pages = remember(picks) { picks.chunked(9).ifEmpty { listOf(emptyList()) } }
    val pagerState = rememberPagerState { pages.size }

    var picking by remember { mutableStateOf(false) }
    var pickedId by remember { mutableStateOf<Long?>(null) }
    val pickPop = remember { Animatable(1f) }

    fun pickRandom() {
        if (picking || picks.isEmpty()) return
        picking = true
        sounds.prepare()
        scope.launch {
            try {
                val winner = picks.random()
                val winPage = (picks.indexOfFirst { it.id == winner.id } / 9).coerceIn(0, pages.lastIndex)
                pagerState.animateScrollToPage(winPage)
                val onPage = pages.getOrNull(winPage).orEmpty()
                repeat(9) { hop ->
                    pickedId = onPage.filter { it.id != pickedId }.randomOrNull()?.id ?: winner.id
                    sounds.tick()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    delay(45L + hop * 20L)
                }
                pickedId = winner.id
                sounds.win()
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                pickPop.snapTo(1f)
                pickPop.animateTo(1.1f, tween(120))
                pickPop.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 380f))
                onVideoClick(winner)
            } finally {
                picking = false
                pickedId = null
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 24.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (!profilePicUri.isNullOrBlank()) {
                    AsyncImage(
                        model = profilePicUri,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF282830)),
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF282830)),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Quick picks",
                    fontSize = 32.sp,
                    lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-1.1).sp,
                    color = Color.White,
                )
            }

            if (picks.isNotEmpty()) {
                MochyHeroPill(
                    kind = if (picking) HeroPillKind.Picking else HeroPillKind.Random,
                    label = if (picking) "picking" else "Random",
                    enabled = !picking,
                    onClick = ::pickRandom,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // Direct recap launchers inside Summon sheet
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E))
                    .border(0.75.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                    .clickable(enabled = !picking, onClick = onOpenMonthlyRewind)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text("Monthly Rewind", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFF1C1C1E))
                    .border(0.75.dp, Color(0xFFF5E27A).copy(alpha = 0.38f), CircleShape)
                    .clickable(enabled = !picking, onClick = onOpenRewrap2026)
                    .padding(horizontal = 13.dp, vertical = 7.dp),
            ) {
                Text("2026 Rewrap", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFF5E27A))
            }
        }

        Spacer(Modifier.height(16.dp))

        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 12.dp,
            userScrollEnabled = !picking,
            modifier = Modifier.fillMaxWidth(),
        ) { page ->
            val pageTiles = pages.getOrNull(page).orEmpty()
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF161619))
                    .padding(14.dp),
            ) {
                repeat(3) { rowIdx ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        repeat(3) { colIdx ->
                            val video = pageTiles.getOrNull(rowIdx * 3 + colIdx)
                            if (video != null) {
                                val isPicked = pickedId == video.id
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .graphicsLayer {
                                            val s = if (isPicked) pickPop.value else 1f
                                            scaleX = s
                                            scaleY = s
                                        }
                                        .clip(RoundedCornerShape(14.dp))
                                        .border(
                                            width = if (isPicked) 2.5.dp else 0.5.dp,
                                            color = if (isPicked) Color.White else Color.White.copy(alpha = 0.08f),
                                            shape = RoundedCornerShape(14.dp),
                                        )
                                        .clickable(enabled = !picking) { onVideoClick(video) },
                                ) {
                                    AsyncImage(
                                        model = video.thumbnailModel(),
                                        contentDescription = video.displayName,
                                        contentScale = ContentScale.Crop,
                                        placeholder = blank,
                                        error = blank,
                                        fallback = blank,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .align(Alignment.BottomCenter)
                                            .background(
                                                Brush.verticalGradient(
                                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.84f)),
                                                ),
                                            )
                                            .padding(horizontal = 6.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = video.displayName,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color.White.copy(alpha = 0.04f)),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Exact Mochy 33dp translucent light pill with spring glyph swap */
@Composable
private fun MochyHeroPill(
    kind: HeroPillKind,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val hasDie = kind == HeroPillKind.Roll || kind == HeroPillKind.Rolling ||
        kind == HeroPillKind.Random || kind == HeroPillKind.Picking
    Box(
        modifier = modifier
            .press3D(maxTilt = 3f, pressedScale = 0.94f)
            .height(33.dp)
            .clip(RoundedCornerShape(50))
            .background(HeroPillFill)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = kind to label,
            transitionSpec = { heroGlyphSwap() },
            label = "heroPill",
        ) { (current, text) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(33.dp)
                    .padding(
                        start = when (current) {
                            HeroPillKind.Play, HeroPillKind.Rewrap -> 19.dp
                            HeroPillKind.Share -> 16.dp
                            HeroPillKind.Summon -> 17.dp
                            HeroPillKind.Roll, HeroPillKind.Rolling, HeroPillKind.Random, HeroPillKind.Picking -> 11.dp
                        },
                        end = if (hasDie) 13.dp else 17.dp,
                    ),
            ) {
                when (current) {
                    HeroPillKind.Play, HeroPillKind.Rewrap -> {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = HeroPillContent,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                    }
                    HeroPillKind.Share -> {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = HeroPillContent,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                    }
                    HeroPillKind.Roll, HeroPillKind.Rolling, HeroPillKind.Random, HeroPillKind.Picking -> {
                        GachaDie(spinning = current == HeroPillKind.Rolling || current == HeroPillKind.Picking)
                        Spacer(Modifier.width(8.dp))
                    }
                    HeroPillKind.Summon -> Unit
                }
                Text(
                    text = text,
                    style = HeroLabelStyle.copy(fontSize = 14.sp),
                    color = HeroPillContent,
                    maxLines = 1,
                )
                if (current == HeroPillKind.Summon) {
                    Spacer(Modifier.width(5.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = HeroPillContent,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

/** Exact Mochy 21dp tumbling 5-pip die */
@Composable
private fun GachaDie(spinning: Boolean) {
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(spinning) {
        if (spinning) {
            while (true) {
                rotation.animateTo(rotation.value + 360f, tween(620, easing = LinearEasing))
            }
        } else {
            val rest = (rotation.value / 90f).roundToInt() * 90f
            rotation.animateTo(rest, spring(dampingRatio = 0.45f, stiffness = 300f))
        }
    }

    Canvas(
        modifier = Modifier
            .size(21.dp)
            .graphicsLayer { rotationZ = rotation.value },
    ) {
        drawRoundRect(
            color = Color.White,
            cornerRadius = CornerRadius(4.5.dp.toPx()),
        )
        val pip = 2.1.dp.toPx()
        val near = size.width * 0.28f
        val far = size.width * 0.72f
        val mid = size.width / 2f
        listOf(
            Offset(near, near), Offset(far, near),
            Offset(mid, mid),
            Offset(near, far), Offset(far, far),
        ).forEach { center ->
            drawCircle(color = GachaPipColor, radius = pip, center = center)
        }
    }
}

/** Smooth page container reproducing Mochi's curved wipe fade without self-sampling */
@Composable
private fun MochyPageFrame(
    pageOffset: () -> Float,
    curve: () -> Float,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer {
                val d = pageOffset()
                val a = abs(d)
                translationX = -d * size.width * (0.28f + 0.14f * curve())
                alpha = if (a >= 0.999f) 0f else (1f - a * 0.85f).coerceIn(0f, 1f)
            },
        content = content,
    )
}

/** Exact Mochy HeroScrims formula folded into one vertical pass fading seamlessly to #000000 */
@Composable
private fun MochyHeroScrims() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawWithCache {
                val topEnd = 0.463f
                val bottomStart = 0.533f
                val bottomEnd = 0.989f
                val scrim = Brush.verticalGradient(
                    0f to heroScrimBlack(0.86f),
                    0.475f * topEnd to heroScrimBlack(0.59f),
                    topEnd to heroScrimBlack(0f),
                    bottomStart to heroScrimBlack(0f),
                    bottomStart + 0.457f * (bottomEnd - bottomStart) to heroScrimBlack(0.59f),
                    bottomEnd to heroScrimBlack(1f),
                    1f to heroScrimBlack(1f),
                    startY = 0f,
                    endY = size.height,
                )
                onDrawBehind { drawRect(scrim) }
            },
    )
}

private fun heroScrimBlack(gradient: Float): Color =
    Color.Black.copy(alpha = 1f - (1f - HeroDim) * (1f - gradient))

private fun Modifier.heroTuck(): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    val tuck = HeroSectionTuck.roundToPx()
    layout(placeable.width, (placeable.height - tuck).coerceAtLeast(0)) {
        placeable.place(0, 0)
    }
}

private fun Modifier.mochyMediaDrift(pageOffset: () -> Float): Modifier = graphicsLayer {
    val d = pageOffset().coerceIn(-1f, 1f)
    val scale = 1f + 2f * PageMediaTravel * abs(d)
    scaleX = scale
    scaleY = scale
    translationX = d * size.width * PageMediaTravel
}

private fun Modifier.mochyTextDrift(pageOffset: () -> Float): Modifier = graphicsLayer {
    val d = pageOffset()
    translationX = d * size.width * (PageTextTravel + PageMediaTravel)
    alpha = (1f - abs(d) * 1.9f).coerceIn(0f, 1f)
}

private fun <S> AnimatedContentTransitionScope<S>.heroGlyphSwap(): ContentTransform =
    (scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f, stiffness = 650f)) + fadeIn(tween(130)))
        .togetherWith(scaleOut(targetScale = 0.6f, animationSpec = tween(110)) + fadeOut(tween(90)))
        .using(SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.75f, stiffness = 520f) })

private fun <S> AnimatedContentTransitionScope<S>.heroLabelSwap(): ContentTransform =
    (slideInVertically(spring(dampingRatio = 0.8f, stiffness = 420f)) { it / 3 } + fadeIn(tween(220)))
        .togetherWith(slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(140)))
        .using(SizeTransform(clip = false))

private fun Video.playableUri(): Uri? {
    uriString.takeIf { it.isNotBlank() }?.let { return runCatching { it.toUri() }.getOrNull() }
    path.takeIf { it.isNotBlank() }?.let { return Uri.fromFile(File(it)) }
    return null
}

private fun Video.thumbnailModel(): String? =
    artworkUri?.takeIf { it.isNotBlank() }
        ?: uriString.takeIf { it.isNotBlank() }
        ?: path.takeIf { it.isNotBlank() }

private fun reelDistance(index: Int, reel: Float, count: Int): Float {
    if (count <= 0) return 0f
    var d = (reel - index) % count
    if (d < -count / 2f) d += count
    if (d >= count / 2f) d -= count
    return d
}

private fun refreshHiddenCandidates(state: MochyGachaState, pool: List<Video>): List<Video> {
    val current = state.candidates
    val uniquePool = pool.distinctBy { it.id }
    if (current.isEmpty()) return uniquePool.shuffled().take(GachaCandidates)
    val spare = uniquePool
        .filter { candidate -> current.none { it.id == candidate.id } }
        .shuffled()
        .iterator()
    val reel = state.reel.value
    return current.mapIndexed { index, video ->
        if (abs(reelDistance(index, reel, current.size)) > 2.5f && spare.hasNext()) spare.next() else video
    }
}

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private fun easedShade(height: Float, alphaAt: (Float) -> Float): LinearGradient {
    val steps = 24
    val positions = FloatArray(steps + 1) { it / steps.toFloat() }
    val colors = IntArray(steps + 1) {
        android.graphics.Color.argb((alphaAt(positions[it]) * 255f).roundToInt(), 0, 0, 0)
    }
    return LinearGradient(0f, 0f, 0f, height, colors, positions, Shader.TileMode.CLAMP)
}

private fun settleColor(from: Color, to: Color, fraction: Float): Color {
    val next = lerp(from, to, fraction)
    return if (
        abs(next.red - to.red) < 0.002f &&
        abs(next.green - to.green) < 0.002f &&
        abs(next.blue - to.blue) < 0.002f &&
        abs(next.alpha - to.alpha) < 0.002f
    ) to else next
}

private fun shiftBrightness(rgb: Int, minValue: Float, maxValue: Float, maxSaturation: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(rgb, hsv)
    hsv[1] = hsv[1].coerceAtMost(maxSaturation)
    hsv[2] = hsv[2].coerceIn(minValue, maxValue)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private val gachaTintCache = android.util.LruCache<String, GachaTint>(64)
private val darkCoverTintCache = android.util.LruCache<String, Color>(64)

private suspend fun extractGachaTint(context: Context, data: String): GachaTint? = withContext(Dispatchers.IO) {
    gachaTintCache.get(data)?.let { return@withContext it }
    try {
        val request = ImageRequest.Builder(context)
            .data(data)
            .size(64)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@withContext null
        val palette = Palette.from(bitmap).maximumColorCount(12).generate()
        val lit = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.dominantSwatch ?: return@withContext null
        val deep = palette.darkVibrantSwatch ?: palette.darkMutedSwatch ?: palette.mutedSwatch ?: lit
        GachaTint(
            light = shiftBrightness(lit.rgb, minValue = 0.78f, maxValue = 1f, maxSaturation = 0.8f),
            deep = shiftBrightness(deep.rgb, minValue = 0.28f, maxValue = 0.5f, maxSaturation = 0.85f),
        ).also { gachaTintCache.put(data, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal suspend fun extractDarkCoverTint(context: Context, data: String): Color? = withContext(Dispatchers.IO) {
    darkCoverTintCache.get(data)?.let { return@withContext it }
    try {
        val request = ImageRequest.Builder(context)
            .data(data)
            .size(64)
            .allowHardware(false)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
        val bitmap = context.imageLoader.execute(request).image?.toBitmap() ?: return@withContext null
        val palette = Palette.from(bitmap).maximumColorCount(12).generate()
        val swatch = palette.vibrantSwatch ?: palette.dominantSwatch ?: palette.mutedSwatch ?: return@withContext null
        Color(swatch.rgb).also { darkCoverTintCache.put(data, it) }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}
