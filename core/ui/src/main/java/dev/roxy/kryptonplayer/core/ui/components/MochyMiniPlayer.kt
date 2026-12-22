/*
 * Mini player pill, transport glyphs, 3D press tilt, and swipe physics ported and adapted from
 * Mochy Music v10.4.0 (commit 5812043e), GPL-3.0:
 * https://github.com/realidkroo/Mochy-Music
 * (ui/player/MorphingCover.kt, ui/player/flagship/TransportIcons.kt, ui/component/BottomSheet.kt)
 */
package dev.roxy.kryptonplayer.core.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.roxy.kryptonplayer.core.common.playback.PlaybackController
import dev.roxy.kryptonplayer.core.common.playback.PlaybackMediaItem
import dev.roxy.kryptonplayer.core.common.playback.PlaybackStateSnapshot
import dev.roxy.kryptonplayer.core.ui.R as CoreUiR
import dev.roxy.kryptonplayer.core.ui.liquidglass.PlatformBackdrop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.absoluteValue
import kotlin.math.floor

// Exact Mochy Music v10.4.0 phone mini pill constants
private val MiniPillHeight = 64.dp
private val MiniPillCornerRadius = 20.dp
private val MiniPillShape = RoundedCornerShape(MiniPillCornerRadius)
private val MiniPillArtSize = 48.dp
private val MiniPillArtCorner = 12.dp
private val MiniPillArtShape = RoundedCornerShape(MiniPillArtCorner)
private val MiniButtonSlot = 36.dp
private val MiniPlayHeight = 19.dp
private val MiniSkipWidth = 19.dp

// Mochy gesture thresholds & springs (BottomSheet.kt)
private val MiniOpenTravel = 36.dp
private val MiniDismissCommit = 48.dp
private val MiniReleaseSpeed = 300.dp
private const val MiniPillMaxTilt = 6f
private const val MiniPillPressedScale = 0.97f
private const val MiniSquashLow = 0.5f

private val PillTiltSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 420f,
)
private val HorizontalReturnSpring = spring<Float>(
    dampingRatio = 0.90f,
    stiffness = 320f,
)
private val VerticalReturnSpring = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = 420f,
)

private val MiniPillShadow = Shadow(
    radius = 14.dp,
    color = Color.Black.copy(alpha = 0.38f),
    spread = 1.dp,
)
private val MiniPillTintBackdrop = Color(0xCC121318)
private val MiniPillTintFallback = Color(0xEB121318)
private val MiniPillBorderBrush = Brush.verticalGradient(
    colors = listOf(
        Color.White.copy(alpha = 0.18f),
        Color.White.copy(alpha = 0.06f),
    ),
)
private val MiniButtonHighlight = RoundedHighlight(
    cornerRadius = 22.dp,
    spillX = 4.dp,
    spillY = 4.dp,
    color = Color.White.copy(alpha = 0.10f),
)
private val MiniIconSwap = (
    fadeIn(tween(160)) + scaleIn(tween(220, easing = FastOutSlowInEasing), initialScale = 0.6f)
    ) togetherWith (
    fadeOut(tween(120)) + scaleOut(tween(160), targetScale = 0.6f)
    )

// Exact vector paths from Mochy Music res/drawable/transport_play.xml & transport_skip.xml
private const val PLAY_TRIANGLE_PATH =
    "M501.5 62.3135C515.5 70.3964 515.5 90.6036 501.5 98.6865L424.25 143.287C410.25 151.37 392.75 141.266 392.75 125.1L392.75 35.8997C392.75 19.7339 410.25 9.63025 424.25 17.7132L501.5 62.3135Z"
private const val SKIP_TRIANGLE_PATH =
    "M845.767 68.4406C854.832 74.36 854.832 87.64 845.767 93.5594L779.451 136.864C769.474 143.379 756.25 136.22 756.25 124.304L756.25 37.6958C756.25 25.78 769.474 18.6214 779.451 25.1364L845.767 68.4406Z"

@Immutable
private class MochyTransportShapes(
    val play: Path,
    val playSize: Size,
    val skip: Path,
    val skipSize: Size,
    val skipStep: Float = 61f,
    val pairWidth: Float = 157.32f,
    val playShift: Float = 12.88f,
)

@Composable
private fun rememberMochyTransportShapes(): MochyTransportShapes = remember {
    val playPath = PathParser().parsePathString(PLAY_TRIANGLE_PATH).toPath().apply {
        translate(Offset(-392.75f, -14.87f))
    }
    val skipPath = PathParser().parsePathString(SKIP_TRIANGLE_PATH).toPath().apply {
        translate(Offset(-756.25f, -22.67f))
    }
    MochyTransportShapes(
        play = playPath,
        playSize = Size(119.25f, 131.26f),
        skip = skipPath,
        skipSize = Size(96.32f, 116.66f),
    )
}

@Stable
private class MochyPlayGlyphState(playing: Boolean) {
    val squash = Animatable(1f)
    var showsPause by mutableStateOf(playing)
        private set

    suspend fun swapTo(playing: Boolean) {
        if (playing == showsPause && squash.value == 1f) return
        squash.animateTo(MiniSquashLow, tween(durationMillis = 110, easing = FastOutLinearInEasing))
        showsPause = playing
        squash.animateTo(1f, spring(dampingRatio = 0.34f, stiffness = 420f))
    }
}

@Stable
private class MochySkipCycleState {
    val position = Animatable(0f)
    var target by mutableIntStateOf(0)
        private set

    suspend fun step() {
        target += 1
        position.animateTo(target.toFloat(), spring(dampingRatio = 0.6f, stiffness = 320f))
    }

    fun phase(): Float {
        val f = position.value - (target - 1)
        return if (f >= 0f) f else position.value - floor(position.value)
    }
}

@Stable
private class MiniPillPressState {
    val amount = Animatable(0f)
    var normalizedX = 0f
    var normalizedY = 0f
}

/**
 * Floating frosted-glass mini player ported from Mochy Music v10.4.0:
 * - No close/cross button: swipe **down** (>= 48.dp, strictly vertical) to dismiss and stop.
 * - Swipe **up** (or tap) to open the full player.
 * - Swipe **left/right** with resistance and velocity detection to skip next / previous.
 * - 3D press tilt anchored at the finger contact point.
 * - Exact Mochy squashing Play/Pause and twin-triangle Skip glyphs, plus right-edge text fade.
 */
@Composable
fun MochyMiniPlayerPill(
    playbackController: PlaybackController,
    playbackState: PlaybackStateSnapshot,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier,
    horizontalInset: Dp = 24.dp,
    backdrop: PlatformBackdrop? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val currentItem = playbackState.currentItem ?: return
    val currentState by rememberUpdatedState(playbackState)
    val currentOnOpen by rememberUpdatedState(onOpenPlayer)
    val currentOnDismiss by rememberUpdatedState(onDismiss)

    val haptics = LocalMochyHaptics.current
    val layoutDirection = LocalLayoutDirection.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val pillPress = remember { MiniPillPressState() }
    val skipCycle = remember { MochySkipCycleState() }

    val openTravelPx = with(density) { MiniOpenTravel.toPx() }
    val dismissPx = with(density) { MiniDismissCommit.toPx() }
    val releaseSpeedPx = with(density) { MiniReleaseSpeed.toPx() }

    val isBuffering = playbackState.isBuffering || playbackState.isLoading
    val hasError = playbackState.error != null
    val hasEnded = playbackState.isEnded && !playbackState.isPlaying

    val title = remember(currentItem.mediaId, currentItem.title, currentItem.uri) {
        currentItem.title.ifBlank {
            currentItem.uri.lastPathSegment
                ?.substringBeforeLast('.')
                ?.takeIf { it.isNotBlank() }
                ?: "Unknown Media"
        }
    }
    val sourceLabel = remember(currentItem.uri) { resolveMiniSourceLabel(currentItem) }
    val statusLabel = when {
        hasError -> playbackState.error?.message?.takeIf { it.isNotBlank() } ?: "Playback error"
        playbackState.isLoading -> "Loading…"
        playbackState.isBuffering -> "Buffering…"
        hasEnded -> "Ended · Tap to replay"
        !currentItem.artist.isNullOrBlank() -> currentItem.artist.orEmpty()
        !playbackState.isPlaying -> "Paused · $sourceLabel"
        else -> sourceLabel
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 460.dp)
                .height(MiniPillHeight)
                // 3D press tilt tracking (identical to Mochy BottomSheet.kt PillPress)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (size.width > 0 && size.height > 0) {
                            pillPress.normalizedX = ((down.position.x / size.width) * 2f - 1f).coerceIn(-1f, 1f)
                            pillPress.normalizedY = ((down.position.y / size.height) * 2f - 1f).coerceIn(-1f, 1f)
                        }
                        scope.launch { pillPress.amount.animateTo(1f, PillTiltSpring) }
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.none { it.pressed }) break
                        }
                        scope.launch { pillPress.amount.animateTo(0f, PillTiltSpring) }
                    }
                }
                // Full Mochy directional gesture controller: left/right skip, up open, down dismiss
                .pointerInput(playbackController, layoutDirection) {
                    val velocityTracker = VelocityTracker()
                    var dragStartTime = 0L
                    var totalHorizontal = 0f
                    var totalVertical = 0f
                    var dragOffsetX = 0f
                    var dragOffsetY = 0f
                    var mode = 0 // 0 = undecided, 1 = horizontal, 2 = vertical
                    var dismissed = false

                    detectDragGestures(
                        onDragStart = {
                            dragStartTime = System.currentTimeMillis()
                            totalHorizontal = 0f
                            totalVertical = 0f
                            dragOffsetX = offsetX.value
                            dragOffsetY = offsetY.value
                            mode = 0
                            dismissed = false
                            velocityTracker.resetTracking()
                        },
                        onDragCancel = {
                            velocityTracker.resetTracking()
                            mode = 0
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            scope.launch { offsetX.animateTo(0f, HorizontalReturnSpring) }
                            scope.launch { offsetY.animateTo(0f, VerticalReturnSpring) }
                        },
                        onDragEnd = {
                            val velocity = velocityTracker.calculateVelocity()
                            velocityTracker.resetTracking()
                            val elapsedMs = (System.currentTimeMillis() - dragStartTime).coerceAtLeast(1L)
                            val horizVelPxPerMs = totalHorizontal / elapsedMs
                            val currentOffsetX = if (mode == 1) dragOffsetX else offsetX.value
                            val currentOffsetY = if (mode == 2) dragOffsetY else offsetY.value

                            if (mode == 1) {
                                val shouldChange = (currentOffsetX.absoluteValue > 50f && horizVelPxPerMs.absoluteValue > 0.45f) ||
                                    currentOffsetX.absoluteValue > size.width / 3f
                                if (shouldChange) {
                                    if (currentOffsetX > 0f && currentState.hasPrevious) {
                                        haptics.play(HapticCue.SKIP)
                                        playbackController.seekToPrevious()
                                    } else if (currentOffsetX < 0f && currentState.hasNext) {
                                        haptics.play(HapticCue.SKIP)
                                        scope.launch { skipCycle.step() }
                                        playbackController.seekToNext()
                                    }
                                }
                            } else if (mode == 2 && !dismissed) {
                                val openTriggered = velocity.y < -releaseSpeedPx || -currentOffsetY >= openTravelPx
                                val dismissTriggered = totalVertical >= dismissPx && abs(totalVertical) > abs(totalHorizontal) * 2f
                                when {
                                    openTriggered -> {
                                        haptics.play(HapticCue.SHEET_OPEN)
                                        currentOnOpen()
                                    }
                                    dismissTriggered -> {
                                        dismissed = true
                                        haptics.play(HapticCue.SHEET_CLOSE)
                                        val dismissAction = currentOnDismiss
                                        if (dismissAction != null) {
                                            dismissAction()
                                        } else {
                                            playbackController.stop(clearPlaylist = true)
                                        }
                                    }
                                }
                            }

                            mode = 0
                            dragOffsetX = 0f
                            dragOffsetY = 0f
                            scope.launch { offsetX.animateTo(0f, HorizontalReturnSpring) }
                            scope.launch { offsetY.animateTo(0f, VerticalReturnSpring) }
                        },
                        onDrag = { change, dragAmount ->
                            if (dismissed) return@detectDragGestures
                            velocityTracker.addPointerInputChange(change)
                            val dx = if (layoutDirection == LayoutDirection.Rtl) -dragAmount.x else dragAmount.x
                            val dy = dragAmount.y
                            totalHorizontal += dx
                            totalVertical += dy

                            if (mode == 0 && (abs(totalHorizontal) > 6f || abs(totalVertical) > 6f)) {
                                mode = if (abs(totalHorizontal) >= abs(totalVertical)) 1 else 2
                            }

                            if (mode == 1) {
                                val widthHalf = (size.width / 2f).coerceAtLeast(1f)
                                val hasTarget = (dx > 0f && currentState.hasPrevious) || (dx < 0f && currentState.hasNext) ||
                                    (dragOffsetX > 0f && currentState.hasPrevious) || (dragOffsetX < 0f && currentState.hasNext)
                                val resistBase = 1f - (dragOffsetX.absoluteValue / widthHalf).coerceIn(0f, 0.8f)
                                val factor = if (hasTarget) resistBase else resistBase * 0.25f
                                dragOffsetX = (dragOffsetX + dx * factor).coerceIn(-widthHalf * 0.9f, widthHalf * 0.9f)
                                val targetX = dragOffsetX
                                scope.launch { offsetX.snapTo(targetX) }
                                change.consume()
                            } else if (mode == 2) {
                                dragOffsetY = (dragOffsetY + dy * 0.72f).coerceIn(-openTravelPx * 1.6f, dismissPx * 1.7f)
                                val targetY = dragOffsetY
                                scope.launch { offsetY.snapTo(targetY) }
                                if (totalVertical >= dismissPx && abs(totalVertical) > abs(totalHorizontal) * 2f) {
                                    dismissed = true
                                    haptics.play(HapticCue.SHEET_CLOSE)
                                    val dismissAction = currentOnDismiss
                                    if (dismissAction != null) {
                                        dismissAction()
                                    } else {
                                        playbackController.stop(clearPlaylist = true)
                                    }
                                }
                                change.consume()
                            }
                        },
                    )
                },
        ) {
            // Subtle skip hint glyph appearing behind the sliding pill (only when a neighbour exists)
            val hx = offsetX.value
            if (hx > 22f && playbackState.hasPrevious) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = (hx / 110f).coerceIn(0f, 0.85f)),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 10.dp)
                        .size(22.dp),
                )
            } else if (hx < -22f && playbackState.hasNext) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = (-hx / 110f).coerceIn(0f, 0.85f)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 10.dp)
                        .size(22.dp),
                )
            }

            // Frosted-glass pill with Mochy's 3D press tilt, vertical dismiss fade, and NO close button
            MochyFrostedGlass(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = pillPress.amount.value
                        val pressScale = 1f - (1f - MiniPillPressedScale) * t
                        val dismissProgress = (offsetY.value / (dismissPx * 1.5f)).coerceIn(0f, 1f)
                        translationX = offsetX.value
                        translationY = offsetY.value
                        scaleX = pressScale * (1f - 0.04f * dismissProgress)
                        scaleY = pressScale * (1f - 0.04f * dismissProgress)
                        alpha = 1f - 0.45f * dismissProgress
                        if (t > 0.001f) {
                            rotationX = -pillPress.normalizedY * MiniPillMaxTilt * t
                            rotationY = pillPress.normalizedX * MiniPillMaxTilt * t
                            cameraDistance = (size.width * 3f).coerceAtLeast(8f)
                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                        } else {
                            rotationX = 0f
                            rotationY = 0f
                        }
                    }
                    .dropShadow(MiniPillShape, MiniPillShadow)
                    .clip(MiniPillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Button,
                        onClick = {
                            haptics.play(HapticCue.TICK)
                            currentOnOpen()
                        },
                    ),
                blurRadius = 24.dp,
                tintColor = if (backdrop != null) MiniPillTintBackdrop else MiniPillTintFallback,
                borderColor = Color.Transparent,
                cornerRadius = MiniPillCornerRadius,
                progressive = backdrop == null,
                backdrop = backdrop,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .border(width = 0.5.dp, brush = MiniPillBorderBrush, shape = MiniPillShape),
                ) {
                    // Subtle hairline progress along the pill bottom
                    MochyMiniProgressBar(
                        positionMs = playbackState.currentPositionMs,
                        durationMs = playbackState.durationMs,
                        isBuffering = isBuffering,
                        hasError = hasError,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 18.dp),
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 8.dp, end = 12.dp),
                    ) {
                        // 1. 48dp squircle cover art (8dp inset from pill edges — exact Mochy geometry)
                        MochyMiniThumbnail(
                            item = currentItem,
                            isBuffering = isBuffering,
                        )

                        Spacer(modifier = Modifier.width(12.dp))

                        // 2. Title + status/source with Mochy's right-edge gradient fade (no harsh ellipsis)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    compositingStrategy = CompositingStrategy.Offscreen
                                    translationX = offsetX.value * 0.14f
                                }
                                .drawWithCache {
                                    val fade = Brush.horizontalGradient(
                                        0f to Color.Black,
                                        0.82f to Color.Black,
                                        1f to Color.Transparent,
                                    )
                                    onDrawWithContent {
                                        drawContent()
                                        drawRect(brush = fade, blendMode = BlendMode.DstIn)
                                    }
                                },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Column(verticalArrangement = Arrangement.Center) {
                                Text(
                                    text = title,
                                    color = Color(0xFFF5F5F7),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                                Text(
                                    text = statusLabel,
                                    color = if (hasError) MochiTokens.DestructiveAccent else Color(0xFFAEB3AA),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Normal,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // 3. Play / Pause (or Replay) with Mochy squash morph
                        MochyMiniIconButton(
                            contentDescription = when {
                                hasEnded -> "Replay"
                                playbackState.isPlaying -> "Pause"
                                else -> "Play"
                            },
                            onClick = {
                                haptics.play(if (playbackState.isPlaying && !hasEnded) HapticCue.PAUSE else HapticCue.PLAY)
                                if (hasEnded) {
                                    playbackController.play()
                                } else {
                                    playbackController.togglePlayPause()
                                }
                            },
                        ) {
                            AnimatedContent(
                                targetState = hasEnded,
                                transitionSpec = { MiniIconSwap },
                                contentAlignment = Alignment.Center,
                                label = "mochyMiniPlayIcon",
                            ) { ended ->
                                if (ended) {
                                    Icon(
                                        painter = painterResource(CoreUiR.drawable.mochy_ic_replay),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                } else {
                                    MochyAnimatedPlayGlyph(
                                        playing = playbackState.isPlaying,
                                        color = Color.White,
                                        height = MiniPlayHeight,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        // 4. Skip Next twin-triangle glyph (NO close/cross button)
                        val skipEnabled = playbackState.hasNext
                        MochyMiniIconButton(
                            contentDescription = "Next",
                            enabled = skipEnabled,
                            onClick = {
                                haptics.play(HapticCue.SKIP)
                                scope.launch { skipCycle.step() }
                                playbackController.seekToNext()
                            },
                        ) {
                            MochyAnimatedSkipGlyph(
                                cycle = skipCycle,
                                backwards = false,
                                color = Color.White.copy(alpha = if (skipEnabled) 1f else 0.30f),
                                width = MiniSkipWidth,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MochyMiniIconButton(
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(MiniButtonSlot)
            .pressBounce(interactionSource = interactionSource, pressedScale = 0.86f)
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = MiniButtonHighlight,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        icon()
    }
}

@Composable
private fun MochyAnimatedPlayGlyph(
    playing: Boolean,
    color: Color,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val shapes = rememberMochyTransportShapes()
    val glyph = remember { MochyPlayGlyphState(playing) }
    LaunchedEffect(playing) { glyph.swapTo(playing) }
    Spacer(
        modifier = modifier
            .size(height)
            .drawBehind {
                drawMochyPlayGlyph(shapes, glyph, size.height / shapes.playSize.height, color)
            },
    )
}

private fun DrawScope.drawMochyPlayGlyph(
    shapes: MochyTransportShapes,
    glyph: MochyPlayGlyphState,
    unit: Float,
    color: Color,
) {
    val s = glyph.squash.value
    val cx = size.width / 2f
    val cy = size.height / 2f
    withTransform({ scale(s, s, Offset(cx, cy)) }) {
        if (glyph.showsPause) {
            val playHeight = shapes.playSize.height * unit
            val barW = playHeight * 0.29f
            val barH = playHeight * 0.86f
            val gap = playHeight * 0.145f
            val radius = CornerRadius(barW / 2f)
            drawRoundRect(color, Offset(cx - gap / 2f - barW, cy - barH / 2f), Size(barW, barH), radius)
            drawRoundRect(color, Offset(cx + gap / 2f, cy - barH / 2f), Size(barW, barH), radius)
        } else {
            val w = shapes.playSize.width * unit
            val h = shapes.playSize.height * unit
            withTransform({
                translate(cx + shapes.playShift * unit - w / 2f, cy - h / 2f)
                scale(unit, unit, Offset.Zero)
            }) {
                drawPath(shapes.play, color)
            }
        }
    }
}

@Composable
private fun MochyAnimatedSkipGlyph(
    cycle: MochySkipCycleState,
    backwards: Boolean,
    color: Color,
    width: Dp,
    modifier: Modifier = Modifier,
) {
    val shapes = rememberMochyTransportShapes()
    Spacer(
        modifier = modifier
            .size(width, width * (shapes.skipSize.height / shapes.pairWidth))
            .drawBehind {
                drawMochySkipGlyph(shapes, cycle.phase(), size.width / shapes.pairWidth, color, backwards)
            },
    )
}

private fun DrawScope.drawMochySkipGlyph(
    shapes: MochyTransportShapes,
    phase: Float,
    unit: Float,
    color: Color,
    backwards: Boolean,
) {
    val w = shapes.skipSize.width * unit
    val h = shapes.skipSize.height * unit
    val step = shapes.skipStep * unit
    val left = size.width / 2f - shapes.pairWidth * unit / 2f
    val top = size.height / 2f - h / 2f
    val f = phase.coerceAtLeast(0f)
    val gone = f.coerceAtMost(1f)
    withTransform({ if (backwards) scale(-1f, 1f, Offset(size.width / 2f, size.height / 2f)) }) {
        drawSkipTriangle(shapes, left, top, w, h, unit, scale = f, alpha = (f * 2.5f).coerceIn(0f, 1f), color = color)
        drawSkipTriangle(shapes, left + step * f, top, w, h, unit, scale = 1f, alpha = 1f, color = color)
        if (gone < 1f) {
            drawSkipTriangle(
                shapes,
                left + step + step * 0.8f * gone,
                top,
                w,
                h,
                unit,
                scale = 1f - gone,
                alpha = 1f - gone,
                color = color,
            )
        }
    }
}

private fun DrawScope.drawSkipTriangle(
    shapes: MochyTransportShapes,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
    unit: Float,
    scale: Float,
    alpha: Float,
    color: Color,
) {
    if (scale <= 0.001f || alpha <= 0.001f) return
    withTransform({
        scale(scale, scale, Offset(x + w / 2f, y + h / 2f))
        translate(x, y)
        scale(unit, unit, Offset.Zero)
    }) {
        drawPath(shapes.skip, color, alpha = alpha)
    }
}

@Composable
private fun MochyMiniThumbnail(
    item: PlaybackMediaItem,
    isBuffering: Boolean,
) {
    val artworkUri = item.artworkUri
    val videoUri = item.uri
    val videoUriStr = videoUri.toString()
    val model: Any? = when {
        artworkUri != null && !artworkUri.toString().contains("artwork_default") -> artworkUri
        !videoUriStr.startsWith("http://") &&
            !videoUriStr.startsWith("https://") &&
            !videoUriStr.startsWith("tdlib://") -> videoUri
        else -> null
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(MiniPillArtSize)
            .clip(MiniPillArtShape)
            .background(Color(0xFF1A1B20))
            .border(0.5.dp, Color.White.copy(alpha = 0.14f), MiniPillArtShape),
    ) {
        Icon(
            imageVector = Icons.Rounded.VideoLibrary,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.size(20.dp),
        )
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (isBuffering) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.44f)),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f),
                    strokeWidth = 1.8.dp,
                    strokeCap = StrokeCap.Round,
                )
            }
        }
    }
}

@Composable
private fun MochyMiniProgressBar(
    positionMs: Long,
    durationMs: Long,
    isBuffering: Boolean,
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    val progressFraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.5.dp)
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = 0.10f)),
    ) {
        when {
            hasError -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MochiTokens.DestructiveAccent.copy(alpha = 0.72f)),
            )
            durationMs > 0L -> Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progressFraction)
                    .background(Color.White.copy(alpha = 0.88f)),
            )
            isBuffering -> {
                val transition = rememberInfiniteTransition(label = "mochyMiniProgressPulse")
                val pulse by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 0.75f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 850, easing = LinearEasing),
                        repeatMode = RepeatMode.Reverse,
                    ),
                    label = "mochyMiniProgressAlpha",
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(0.4f)
                        .align(Alignment.Center)
                        .background(Color.White.copy(alpha = pulse)),
                )
            }
        }
    }
}

private fun resolveMiniSourceLabel(item: PlaybackMediaItem): String {
    val uriStr = item.uri.toString()
    val scheme = item.uri.scheme?.lowercase().orEmpty()
    return when {
        scheme == "tdlib" || uriStr.contains("offline_media") -> "Telegram Cloud"
        scheme == "http" || scheme == "https" || scheme == "rtsp" || scheme == "rtmp" || scheme == "rtmps" -> "Network Stream"
        else -> "Local Video"
    }
}
